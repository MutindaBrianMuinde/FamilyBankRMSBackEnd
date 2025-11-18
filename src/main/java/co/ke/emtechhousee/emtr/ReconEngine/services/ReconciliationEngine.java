package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.ExceptionRecord;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.MatchedPair;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidDateFormatException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.IntStream;


@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationEngine {

    private final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd");
    private final SimpleDateFormat TIME_STAMP_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    private final MockService dataService;
    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public ReconciliationResult executeReconciliation(Long glMaintenanceId, String processingDateStr) throws Exception {
            log.info("Reconciliation started for GlMaintenanceId={}, date: {}", glMaintenanceId,  processingDateStr);

            Date processingDate = parseProcessingDate(processingDateStr);
            String executionTimestamp = now();

            GlMaintenance gl = validateAndLoadGl(glMaintenanceId);
            if (gl == null) {
                return ReconciliationResult.glNotEligible(glMaintenanceId, processingDateStr);
            }

            if (gl.getProcessType() != GlMaintenance.ProcessType.RECONCILIATION){
                return ReconciliationResult.skippedNotReconGl(glMaintenanceId, gl.getGlName(), processingDateStr);
            }

            List<Map<String, Object>> coreRecords = dataService.getCoreTips(glMaintenanceId, processingDate);
            List<Map<String, Object>> thirdPartyRecords = dataService.getThirdPartyTips(glMaintenanceId, processingDate);

            coreRecords = coreRecords != null ? coreRecords : Collections.emptyList();
            thirdPartyRecords = thirdPartyRecords != null ? thirdPartyRecords : Collections.emptyList();

            if (coreRecords.isEmpty() && thirdPartyRecords.isEmpty()) {
                log.error("No core records and third party records found for GlMaintenanceId={}", glMaintenanceId);
//                return ReconciliationResult.noDataFound(glMaintenanceId, gl.getGlName(), processingDateStr);
            }

            log.info("Data successfully loaded for GL: {}, core: {}, thirdparty {}", gl.getGlName(), coreRecords.size(), thirdPartyRecords.size());

            return performActualMatching(gl, processingDate, processingDateStr, executionTimestamp, coreRecords, thirdPartyRecords);



    }

    private ReconciliationResult performActualMatching(GlMaintenance gl, Date processingDate, String processingDateStr, String executionTimestamp, List<Map<String, Object>> coreRecords, List<Map<String, Object>> thirdPartyRecords) {
        Long glId = gl.getId();

        List<MatchingRuleConfig> rules = loadActiveRulesOrderdByPriority(glId);
        if (rules.isEmpty()) {
            return handleNoActiveRules(gl, processingDate, processingDateStr, executionTimestamp, coreRecords, thirdPartyRecords);
        }

        List<Transactions> coreTransactions = persistRecords(coreRecords, glId, "CORE", processingDate);
        List<Transactions> thirdPartyTransactions = persistRecords(thirdPartyRecords, glId, "THIRDPARTY", processingDate);

        Set<Integer> matchedCoreIndices = new HashSet<>();
        Set<Integer> matchedThirdPartyIndices = new HashSet<>();
        List<MatchedPair> successfulMatches = new ArrayList<>();

        for (MatchingRuleConfig rule : rules) {
            if (matchedCoreIndices.size() == coreRecords.size()) {
                break;
            }
            log.info("APPLYING RULE [Priority {}] → {}", rule.getPriority(), rule.getMatchingRuleName());

            Map<String, Integer> thirdPartyKeyIndex = buildThirdPartyLookup(thirdPartyRecords, rule, matchedThirdPartyIndices);
            for (int coreIndex = 0; coreIndex < coreRecords.size(); coreIndex++) {
                if (matchedCoreIndices.contains(coreIndex)) {
                    continue;
                }
                String compositeKey = buildCompositeKey(coreRecords.get(coreIndex), rule.getSourceAColumns(), rule);
                if (compositeKey == null) {continue;}

                Integer thirdPartyIndex = thirdPartyKeyIndex.get(compositeKey);
                if (thirdPartyIndex != null &&  !matchedThirdPartyIndices.contains(thirdPartyIndex)) {
                    matchedCoreIndices.add(coreIndex);
                    matchedThirdPartyIndices.add(thirdPartyIndex);

                    Transactions coreTxn = coreTransactions.get(coreIndex);
                    Transactions thirdPartyTxn = thirdPartyTransactions.get(thirdPartyIndex);

                    Date matchDate = processingDate;
                    updateAsMatched(coreTxn, thirdPartyTxn, rule.getMatchingRuleName(), matchDate);

                    successfulMatches.add(MatchedPair.from(coreTxn, thirdPartyTxn, rule.getMatchingRuleName()));
                }
            }
        }

        List<ExceptionRecord> exceptions = new ArrayList<>();
        exceptions.addAll(markUnmatchedAsException(coreTransactions, coreRecords, matchedCoreIndices, "CORE"));
        exceptions.addAll(markUnmatchedAsException(thirdPartyTransactions, thirdPartyRecords, matchedThirdPartyIndices, "THIRDPARTY"));

        entityManager.flush();

        double matchRate = coreRecords.isEmpty() ? 0 : (matchedCoreIndices.size() * 100.0 / coreRecords.size());
        return ReconciliationResult.success(
                gl,
                processingDateStr,
                executionTimestamp,
                coreRecords.size(),
                thirdPartyRecords.size(),
                successfulMatches.size(),
                exceptions.size(),
                successfulMatches,
                exceptions
        );

    }

    public Date parseProcessingDate(String processingDateStr) throws InvalidDateFormatException, ParseException {
        DATE_FORMAT.setLenient(false);
        Date date = DATE_FORMAT.parse(processingDateStr);
        if (!DATE_FORMAT.format(date).equals(processingDateStr)) {
            throw new InvalidDateFormatException();
        }
        return date;
    }

    private GlMaintenance validateAndLoadGl(Long glMaintenanceId) {
        GlMaintenance gl = entityManager.find(GlMaintenance.class, glMaintenanceId);
        return (gl != null && Boolean.TRUE.equals(gl.getStatus()) ? gl : null);
    }

    private List<MatchingRuleConfig> loadActiveRulesOrderdByPriority(Long glId) {
        return entityManager.createQuery("""
                SELECT r FROM MatchingRuleConfig r
                JOIN FETCH r.matchingConfig mc
                WHERE mc.glMaintenance.id = :glId
                  AND mc.status = true
                  AND r.status = true
                ORDER BY r.priority ASC, r.id ASC
                """, MatchingRuleConfig.class)
                .setParameter("glId", glId)
                .getResultList();
    }

    private List<Transactions> persistRecords(
            List<Map<String, Object>> records,
            Long glId,
            String side,
            Date processingDate) {

        GlMaintenance gl = entityManager.getReference(GlMaintenance.class, glId);
        List<Transactions> saved = new ArrayList<>();

        for (Map<String, Object> record : records) {
            Transactions txn = new Transactions();
            txn.setGlMaintenance(gl);
            txn.setSide(side);
            txn.setReconDate(processingDate);
            txn.setStatus(null);
            txn.setDescription("Awaiting reconciliation");

            txn.setRrn(safeString(record.get("RRN")));
            txn.setTranAmount(safeBigDecimal(record.get("AMOUNT")));
            txn.setTranType(safeString(record.get("TRAN_TYPE")));
            txn.setPhoneNumber(safeString(record.get("PHONE")));
            txn.setSourceAccount(safeString(record.get("ACCOUNT")));
            txn.setDestinationAccount(safeString(record.get("ACCOUNT")));
            txn.setCardNumber(safeString(record.get("CARD_NO")));

            for (char c = 'A'; c <= 'Z'; c++) {
                String key = "COLUMN" + c;
                Object val = record.get(key);
                if (val != null) {
                    setDynamicColumn(txn, c, safeString(val));
                }
            }

            entityManager.persist(txn);
            saved.add(txn);
        }
        return saved;
    }

    private void setDynamicColumn(Transactions txn, char column, String value) {
        try {
            var method = Transactions.class.getMethod("setColumn" + column, String.class);
            method.invoke(txn, value);
        } catch (Exception e) {
            log.debug("Column{} not set: {}", column, e.getMessage());
        }
    }



    private String now() {
        return TIME_STAMP_FORMAT.format(new Date());
    }


    private boolean isAmountColumn(String column) {
        String capital = column.toUpperCase();
        return capital.contains("AMOUNT") || capital.contains("FEE") || capital.contains("CHARGE");
    }

    private ReconciliationResult handleNoActiveRules(GlMaintenance gl, Date processingDate, String dateStr, String executedAt, List<Map<String, Object>> core, List<Map<String, Object>> tp) {
        persistRecords(core, gl.getId(), "CORE", processingDate);
        persistRecords(tp, gl.getId(), "THIRDPARTY", processingDate);
        entityManager.flush();
        return ReconciliationResult.noRulesConfigured(gl, dateStr, executedAt);
    }

    private Map<String, Integer> buildThirdPartyLookup(List<Map<String, Object>> tpRecords, MatchingRuleConfig rule, Set<Integer> alreadyMatched) {
        Map<String, Integer> lookup = new HashMap<>();
        List<String> columns = rule.getSourceBColumns();

        for (int i = 0; i < tpRecords.size(); i++) {
            if (alreadyMatched.contains(i)) {
                continue;
            }
            String key = buildCompositeKey(tpRecords.get(i), columns, rule);
            if (key != null) {
                lookup.put(key, i);
            }
        }
        return lookup;
    }

    private String buildCompositeKey(Map<String, Object> record, List<String> columns, MatchingRuleConfig rule) {
        StringBuilder key = new StringBuilder();
        for (String column : columns) {
            Object rawValue = record.get(column);
            if (rawValue == null) return null;

            String normalized;
            if (isAmountColumn(column)) {
                BigDecimal amount = safeBigDecimal(rawValue);
                BigDecimal tol = rule.getTolerance();
                if (tol != null && tol.compareTo(BigDecimal.ZERO) > 0) {
                    amount = amount.subtract(amount.remainder(tol));
                }
                normalized = amount.stripTrailingZeros().toPlainString();
            } else {
                normalized = safeString(rawValue).toUpperCase();
            }
            key.append(normalized).append("|||");
        }
        return key.toString();
    }

    private String safeString(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private BigDecimal safeBigDecimal(Object o) {
        if (o instanceof BigDecimal bd) return bd;
        if (o instanceof Number n) return new BigDecimal(n.toString());
        if (o instanceof String s) {
            try {
                return new BigDecimal(s.replace(",", "").trim());
            } catch (Exception e) {
                return BigDecimal.ZERO;
            }
        }
        return BigDecimal.ZERO;
    }


    private void updateAsMatched(Transactions core, Transactions tp, String ruleName, Date matchDate) {
        core.setStatus(Status.MATCH);
        core.setDescription("Matched by " + ruleName);
        core.setMatchDate(matchDate);
        tp.setStatus(Status.MATCH);
        tp.setMatchDate(matchDate);
        tp.setDescription("Matched by " + ruleName);

    }

    private List<ExceptionRecord> markUnmatchedAsException(List<Transactions> transactions, List<Map<String, Object>> records, Set<Integer> matchedIndices, String side) {
        List<ExceptionRecord> exceptionRecords = new ArrayList<>();
        IntStream.range(0, transactions.size())
                .filter(i -> !matchedIndices.contains(i))
                .forEach(i -> {
                    Transactions transaction = transactions.get(i);
                    transaction.setStatus(Status.EXCEPTION);
                    transaction.setDescription("Unmatched transaction");

                    exceptionRecords.add(ExceptionRecord.from(transaction, records.get(i), side));
                });
        return exceptionRecords;
    }

}


