package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.HelperClasses.ColumnSetter;
import co.ke.emtechhousee.emtr.ReconEngine.HelperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ExceptionRecord;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.MatchedPair;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.IntStream;



@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationEngine {

    private final MockService dataService;
    private final ReconLockRegistry lockRegistry;
    private final ColumnSetter columnSetter;
    private final ReconHelperMethods helperMethods;

    @PersistenceContext
    private EntityManager entityManager;

    public ReconciliationResult executeReconciliation(Long glId, String processingDateStr) throws Exception {
        String lockKey = ReconHelperMethods.buildLockKey(glId, processingDateStr);
        if (!lockRegistry.tryAcquire(lockKey)) {
            throw new IllegalStateException("Reconciliation already running for GL " + glId + " and date " + processingDateStr);
        }

        try {
            log.info("Reconciliation started for GL={}, date={}", glId, processingDateStr);

            Date processingDate = helperMethods.parseProcessingDate(processingDateStr);
            String executionTs = helperMethods.now();

            GlMaintenance gl = validateAndLoadGl(glId);
            if (gl == null) return ReconciliationResult.glNotEligible(glId, processingDateStr);
            if (gl.getProcessType() != GlMaintenance.ProcessType.RECONCILIATION)
                return ReconciliationResult.skippedNotReconGl(glId, gl.getGlName(), processingDateStr);

            List<Map<String, Object>> coreRecords = Optional.ofNullable(dataService.getCoreTips(glId, processingDate))
                    .orElse(Collections.emptyList());
            List<Map<String, Object>> thirdPartyRecords = Optional.ofNullable(dataService.getThirdPartyTips(glId, processingDate))
                    .orElse(Collections.emptyList());

            if (coreRecords.isEmpty() && thirdPartyRecords.isEmpty())
                return ReconciliationResult.noDataFound(glId, gl.getGlName(), processingDateStr);

            List<MatchingRuleConfig> rules = loadActiveRulesOrderedByPriority(glId);
            if (rules.isEmpty()) return ReconciliationResult.noRulesConfigured(gl, processingDateStr, executionTs);

            List<FileConfig> fileConfigs = helperMethods.loadFileConfigs(glId);
            FileConfig coreConfig = fileConfigs.stream()
                    .filter(f -> f.getFileType() == FileConfig.FileType.CORE)
                    .findFirst().orElse(null);
            FileConfig thirdPartyConfig = fileConfigs.stream()
                    .filter(f -> f.getFileType() == FileConfig.FileType.THIRDPARTY)
                    .findFirst().orElse(null);

            FileConfig.FileRole coreRole = coreConfig != null ? coreConfig.getFileRole() : null;
            FileConfig.FileRole thirdPartyRole = thirdPartyConfig != null ? thirdPartyConfig.getFileRole() : null;

            MatchResult matchResult = matchRecords(coreRecords, thirdPartyRecords, rules, processingDate, coreRole, thirdPartyRole);

            return persistResults(gl, processingDate, processingDateStr, executionTs, coreRecords, thirdPartyRecords, matchResult);

        } finally {
            lockRegistry.release(lockKey);
        }
    }

    private static class MatchResult {
        final Map<Integer, Integer> coreToThirdParty = new HashMap<>();
        final Map<Integer, String> coreMatchedByRule = new HashMap<>();
        final Map<String, List<Integer>> coreDuplicates = new HashMap<>();
        final Map<String, List<Integer>> tpDuplicates = new HashMap<>();
    }

    private MatchResult matchRecords(List<Map<String, Object>> core, List<Map<String, Object>> tp, List<MatchingRuleConfig> rules, Date processingDate, FileConfig.FileRole coreRole, FileConfig.FileRole thirdPartyRole) {
        MatchResult result = new MatchResult();
        Set<Integer> matchedTpIndices = new HashSet<>();


        for (MatchingRuleConfig rule : rules) {
            if (result.coreToThirdParty.size() == core.size()) break;
            log.info("Applying rule [priority {}]: {}", rule.getPriority(), rule.getMatchingRuleName());

            Map<String, Integer> tpLookup = buildThirdPartyLookup(tp, rule, matchedTpIndices);

            for (int ci = 0; ci < core.size(); ci++) {
                if (result.coreToThirdParty.containsKey(ci)) continue;
                String key = buildCompositeKey(core.get(ci), rule.getSourceAColumns(), rule);
                if (key == null) continue;

                Integer matchedIndex = tpLookup.get(key);
                if (matchedIndex != null && !matchedTpIndices.contains(matchedIndex)) {
                    result.coreToThirdParty.put(ci, matchedIndex);
                    result.coreMatchedByRule.put(ci, rule.getMatchingRuleName());
                    matchedTpIndices.add(matchedIndex);
                }
            }
        }
        return result;
    }

    @Transactional(rollbackOn = Exception.class)
    protected ReconciliationResult persistResults(
            GlMaintenance gl,
            Date processingDate,
            String processingDateStr,
            String executionTs,
            List<Map<String, Object>> coreRecords,
            List<Map<String, Object>> thirdPartyRecords,
            MatchResult matchResult
    ) {
        List<MatchedPair> matchedPairs = new ArrayList<>();
        for (Map.Entry<Integer, Integer> entry : matchResult.coreToThirdParty.entrySet()) {
            int ci = entry.getKey();
            int tpi = entry.getValue();
            String rule = matchResult.coreMatchedByRule.get(ci);

            Transactions coreTx = buildTransaction(coreRecords.get(ci), gl, "CORE", processingDate, Status.MATCH, "Matched by " + rule);
            Transactions tpTx = buildTransaction(thirdPartyRecords.get(tpi), gl, "THIRDPARTY", processingDate, Status.MATCH, "Matched by " + rule);
            entityManager.persist(coreTx);
            entityManager.persist(tpTx);

            matchedPairs.add(MatchedPair.from(coreTx, tpTx, rule));
        }

        List<ExceptionRecord> exceptions = new ArrayList<>();
        Set<Integer> matchedTpIndices = new HashSet<>(matchResult.coreToThirdParty.values());

        IntStream.range(0, coreRecords.size())
                .filter(i -> !matchResult.coreToThirdParty.containsKey(i))
                .forEach(i -> {
                    Transactions tempTx = buildTransaction(coreRecords.get(i), gl, "CORE", processingDate, Status.EXCEPTION, "Unmatched transaction");
                    entityManager.persist(tempTx);
                    exceptions.add(ExceptionRecord.from(tempTx, coreRecords.get(i), "CORE"));
                });


        IntStream.range(0, thirdPartyRecords.size())
                .filter(i -> !matchedTpIndices.contains(i))
                .forEach(i -> {
                    Transactions tempTx = buildTransaction(thirdPartyRecords.get(i), gl, "THIRDPARTY", processingDate, Status.EXCEPTION, "Unmatched transaction");
                    entityManager.persist(tempTx);
                    exceptions.add(ExceptionRecord.from(tempTx, thirdPartyRecords.get(i), "THIRDPARTY"));
                });

        entityManager.flush();

        return ReconciliationResult.success(
                gl,
                processingDateStr,
                executionTs,
                coreRecords.size(),
                thirdPartyRecords.size(),
                matchedPairs.size(),
                exceptions.size(),
                matchedPairs,
                exceptions
        );
    }

    private Transactions buildTransaction(Map<String, Object> record, GlMaintenance gl, String side, Date reconDate, Status status, String description) {
        Transactions txn = new Transactions();
        txn.setGlMaintenance(gl);
        txn.setSide(side);
        txn.setReconDate(reconDate);
        txn.setStatus(status);
        txn.setDescription(description);
        txn.setRrn(helperMethods.safeString(record.get("rrn")));
        BigDecimal amount = helperMethods.safeBigDecimal(record.get("tranAmount"));
        BigDecimal debitAmount = helperMethods.safeBigDecimal(record.get("debitAmount"));
        BigDecimal creditAmount = helperMethods.safeBigDecimal(record.get("creditAmount"));
        String tranType = helperMethods.safeString(record.get("tranType"));

        if (amount.compareTo(BigDecimal.ZERO) == 0) {
            if (debitAmount.compareTo(BigDecimal.ZERO) != 0) {
                txn.setDebitAmount(debitAmount);
                if (tranType.isEmpty()) txn.setTranType("DEBIT");
                txn.setDebitAmount(debitAmount);
            } else if (creditAmount.compareTo(BigDecimal.ZERO) != 0) {
                txn.setTranAmount(creditAmount);
                if (tranType.isEmpty()) txn.setTranType("CREDIT");
                txn.setCreditAmount(creditAmount);
            }
        } else {
            txn.setTranAmount(amount);
            tranType = normalizeTranType(tranType);
            txn.setTranType(tranType);
            if("DEBIT".equals(tranType)) txn.setDebitAmount(debitAmount);
            if("CREDIT".equals(tranType)) txn.setCreditAmount(creditAmount);
        }

        txn.setPhoneNumber(helperMethods.safeString(record.get(findKey(record, "phone"))));
        txn.setSourceAccount(helperMethods.safeString(record.get("sourceAccount")));
        txn.setDestinationAccount(helperMethods.safeString(record.get("destinationAccount")));
        txn.setCardNumber(helperMethods.safeString(record.get(findKey(record, "card"))));
        txn.setTranId(helperMethods.safeString(record.get("tranId")));
        txn.setTranDate(helperMethods.safeParseDate(record.get("tranDate")));
        txn.setValueDate(helperMethods.safeParseDate(record.get("valueDate")));
        txn.setTranRemarks(helperMethods.safeString(record.get("tranRemarks")));
        for (char c = 'A'; c <= 'Z'; c++) {
            Object val = record.get("COLUMN" + c);
            if (val != null) setDynamicColumn(txn, c, helperMethods.safeString(val));
        }
        return txn;
    }

    private String normalizeTranType(String type) {
        if (type == null) return "";
        type = type.trim().toUpperCase();
        return switch (type) {
            case "C", "CR", "CREDIT" -> "CREDIT";
            case "D", "DR", "DEBIT" -> "DEBIT";
            default -> "";
        };
    }

    private String findKey(Map<String, Object> record, String keyword) {
        if  (keyword == null || keyword.isEmpty() || record == null) return null;
        String lowerKeyword = keyword.toLowerCase();
        for (String key : record.keySet()) {
            if (key!=null && key.toLowerCase().contains(lowerKeyword)) {
                return key;
            }
        }
        return null;
    }

    private void setDynamicColumn(Transactions txn, char column, Object raw) {
        if (raw == null) return;

        String value = raw.toString().trim();
        try {
            Method m = columnSetter.findSetterForColumn(txn, column);
            if (m == null) return;
            Class<?> type = m.getParameterTypes()[0];
            Object parsed = helperMethods.parseValue(value, type);
            if (parsed != null) {
                m.invoke(txn, parsed);
            }

        } catch (Exception ignored) {

        }
    }



    private Map<String, Integer> buildThirdPartyLookup(List<Map<String, Object>> tpRecords, MatchingRuleConfig rule, Set<Integer> alreadyMatched) {
        Map<String, Integer> lookup = new HashMap<>();
        for (int i = 0; i < tpRecords.size(); i++) {
            if (alreadyMatched.contains(i)) continue;
            String key = buildCompositeKey(tpRecords.get(i), rule.getSourceBColumns(), rule);
            if (key != null) lookup.put(key, i);
        }
        return lookup;
    }

    private String buildCompositeKey(Map<String, Object> record, List<String> columns, MatchingRuleConfig rule) {
        StringBuilder sb = new StringBuilder();
        for (String col : columns) {
            Object val = record.get(col);
            if (val == null) return null;
            String normalized;
            if (helperMethods.isAmountColumn(col)) {
                BigDecimal amt = helperMethods.safeBigDecimal(val);
                BigDecimal tol = rule.getTolerance();
                if (tol != null && tol.compareTo(BigDecimal.ZERO) > 0) amt = amt.subtract(amt.remainder(tol));
                normalized = amt.stripTrailingZeros().toPlainString();
            } else {
                normalized = helperMethods.safeString(val).toUpperCase();
            }
            sb.append(normalized).append("|||");
        }
        return sb.toString();
    }

    private List<MatchingRuleConfig> loadActiveRulesOrderedByPriority(Long glId) {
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

    private GlMaintenance validateAndLoadGl(Long glId) {
        GlMaintenance gl = entityManager.find(GlMaintenance.class, glId);
        return (gl != null && Boolean.TRUE.equals(gl.getStatus())) ? gl : null;
    }

}
