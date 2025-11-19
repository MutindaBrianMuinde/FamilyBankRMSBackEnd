package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.HelperClasses.ColumnSetter;
import co.ke.emtechhousee.emtr.ReconEngine.HelperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ExceptionRecord;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.MatchedPair;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository.MatchingRuleConfigRepository;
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
    private final MatchingRuleConfigRepository matchingRuleConfigRepository;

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

            List<MatchingRuleConfig> rules = matchingRuleConfigRepository.findActiveRulesByGlOrderByPriorityAsc(glId);
            if (rules.isEmpty()) return ReconciliationResult.noRulesConfigured(gl, processingDateStr, executionTs);

            MatchingConfig matchingConfig = rules.get(0).getMatchingConfig();
            boolean coreIsSourceA = matchingConfig.getSourceA().equals(MatchingConfig.ColumnRole.SOURCE);

            List<Map<String, Object>> sourceARecords = coreIsSourceA ? coreRecords : thirdPartyRecords;
            List<Map<String, Object>> sourceBRecords = coreIsSourceA ? thirdPartyRecords : coreRecords;

            Map<MatchingRuleConfig, Map<String, Set<Integer>>> sourceADuplicates = new HashMap<>();
            Map<MatchingRuleConfig, Map<String, Set<Integer>>> sourceBDuplicates = new HashMap<>();

            for(MatchingRuleConfig rule : rules) {
                sourceADuplicates.put(rule, findDuplicates(sourceARecords, rule, true));
                sourceBDuplicates.put(rule, findDuplicates(sourceBRecords, rule, false));
            }
            Map<String, List<Integer>> coreDuplicatesIndices = new HashMap<>();
            sourceADuplicates.values().forEach(map -> map.forEach((key, indices) -> coreDuplicatesIndices.put(key, new ArrayList<>(indices))));

            Map<String, List<Integer>> thirdPartyDuplicatesIndices = new HashMap<>();
            sourceBDuplicates.values().forEach(map -> map.forEach((key, indices) -> thirdPartyDuplicatesIndices.put(key, new ArrayList<>(indices))));

            MatchResult matchResult = matchRecords(sourceARecords, sourceBRecords, rules);
            boolean bidirectionalMatching = matchingConfig.getSourceA().equals(matchingConfig.getSourceB());

            if(bidirectionalMatching) {
                MatchResult reverseResult = matchRecords(sourceBRecords, sourceARecords, rules);
                mergeBidirectionalResults(matchResult, reverseResult, sourceARecords.size(), sourceBRecords.size());
            }

            return persistResults(gl, processingDate, processingDateStr, executionTs,
                    sourceARecords, sourceBRecords, matchResult, coreIsSourceA, coreDuplicatesIndices, thirdPartyDuplicatesIndices );

        } finally {
            lockRegistry.release(lockKey);
        }
    }

    private static class MatchResult {
        final Map<Integer, Integer> sourceAToB = new HashMap<>();
        final Map<Integer, String> matchedByRule = new HashMap<>();
    }

    private MatchResult matchRecords(List<Map<String, Object>> sourceA, List<Map<String, Object>> sourceB, List<MatchingRuleConfig> rules) {
        MatchResult result = new MatchResult();
        Set<Integer> matchedBIndices = new HashSet<>();


        for (MatchingRuleConfig rule : rules) {
            if (result.sourceAToB.size() == sourceA.size()) break;
            log.info("Applying rule [priority {}]: {}", rule.getPriority(), rule.getMatchingRuleName());

            Map<String, Integer> lookupB = buildLookup(sourceB, rule, false, matchedBIndices);

            for (int ai = 0; ai < sourceA.size(); ai++) {
                if (result.sourceAToB.containsKey(ai)) continue;
                String key = buildCompositeKey(sourceA.get(ai), rule, true);
                if (key == null) continue;

                Integer matchedIndex = lookupB.get(key);
                if (matchedIndex != null && !matchedBIndices.contains(matchedIndex)) {
                    result.sourceAToB.put(ai, matchedIndex);
                    result.matchedByRule.put(ai, rule.getMatchingRuleName());
                    matchedBIndices.add(matchedIndex);
                }
            }
        }
        return result;
    }

    private Map<String, Integer> buildLookup(List<Map<String, Object>> records, MatchingRuleConfig rule, boolean isSourceA, Set<Integer> skipIndices) {
        Map<String, Integer> lookup = new HashMap<>();
        for (int i = 0; i <= records.size(); i++) {
            if (skipIndices.contains(i)) continue;
            String key = buildCompositeKey(records.get(i), rule, isSourceA);
            if (key != null) lookup.put(key, i);
        }
        return lookup;
    }

    private String buildCompositeKey(Map<String, Object> record, MatchingRuleConfig rule, boolean isSourceA) {
        List<String> columns = isSourceA ? rule.getSourceAColumns() : rule.getSourceBColumns();
        StringBuilder stringBuilder = new StringBuilder();

        for (String column : columns) {
            Object value = record.get(column);
            if (value == null) return null;

            String normalized;
            if (helperMethods.isAmountColumn(column)) {
                BigDecimal amount = helperMethods.safeBigDecimal(value);
                BigDecimal tolerance = rule.getTolerance();
                if (tolerance != null && tolerance.compareTo(BigDecimal.ZERO) > 0) {
                    amount = amount.subtract(amount.remainder(tolerance));
                }
                normalized = amount.stripTrailingZeros().toPlainString();
            } else {
                normalized = helperMethods.safeString(value).toUpperCase().trim();
            }

            stringBuilder.append(normalized).append("|||");
        }
        return stringBuilder.toString();
    }

    @Transactional(rollbackOn = Exception.class)
    protected ReconciliationResult persistResults(
            GlMaintenance gl,
            Date processingDate,
            String processingDateStr,
            String executionTs,
            List<Map<String, Object>> sourceARecords,
            List<Map<String, Object>> sourceBRecords,
            MatchResult matchResult,
            boolean coreIsSourceA,
            Map<String, List<Integer>> coreDuplicatesIndices,
            Map<String, List<Integer>> thirdPartyDuplicatesIndices
    ) {
        List<MatchedPair> matchedPairs = new ArrayList<>();
        for (Map.Entry<Integer, Integer> entry : matchResult.sourceAToB.entrySet()) {
            int ai = entry.getKey();
            int bi = entry.getValue();
            String rule = matchResult.matchedByRule.get(ai);

            Transactions aTx = buildTransaction(sourceARecords.get(ai), gl, coreIsSourceA ? "CORE" : "THIRDPARTY", processingDate, Status.MATCH, "Matched by " + rule);
            Transactions bTx = buildTransaction(sourceBRecords.get(bi), gl, coreIsSourceA ? "THIRDPARTY" : "CORE", processingDate, Status.MATCH, "Matched by " + rule);

            entityManager.persist(aTx);
            entityManager.persist(bTx);
            matchedPairs.add(MatchedPair.from(aTx, bTx, rule));
        }

        List<ExceptionRecord> exceptions = new ArrayList<>();
        Set<Integer> matchedBIndices = new HashSet<>(matchResult.sourceAToB.values());

        IntStream.range(0, sourceARecords.size())
                .filter(i -> !matchResult.sourceAToB.containsKey(i))
                .forEach(i -> {
                    Transactions tx = buildTransaction(sourceARecords.get(i), gl, coreIsSourceA ? "CORE" : "THIRDPARTY", processingDate, Status.EXCEPTION, "Unmatched transaction");
                    entityManager.persist(tx);
                    exceptions.add(ExceptionRecord.from(tx, sourceARecords.get(i), coreIsSourceA ? "CORE" : "THIRDPARTY"));
                });

        IntStream.range(0, sourceBRecords.size())
                .filter(i -> !matchedBIndices.contains(i))
                .forEach(i -> {
                    Transactions tx = buildTransaction(sourceBRecords.get(i), gl, coreIsSourceA ? "THIRDPARTY" : "CORE", processingDate, Status.EXCEPTION, "Unmatched transaction");
                    entityManager.persist(tx);
                    exceptions.add(ExceptionRecord.from(tx, sourceBRecords.get(i), coreIsSourceA ? "THIRDPARTY" : "CORE"));
                });

        entityManager.flush();

        return ReconciliationResult.success(
                gl,
                processingDateStr,
                executionTs,
                sourceARecords.size(),
                sourceBRecords.size(),
                matchResult.sourceAToB.size(),
                sourceARecords.size() + sourceBRecords.size() - matchResult.sourceAToB.size(),
                matchedPairs,
                exceptions,
                coreDuplicatesIndices,
                thirdPartyDuplicatesIndices
        );
    }

    private void mergeBidirectionalResults(MatchResult original, MatchResult reversedMatching, int sourceASize, int sourceBSize) {
        Set<Integer> matchedA = new HashSet<>(original.sourceAToB.keySet());
        Set<Integer> matchedB = new HashSet<>(original.sourceAToB.values());

        for (Map.Entry<Integer, Integer> entry : reversedMatching.sourceAToB.entrySet()) {
            int bIndex = entry.getKey();
            int aIndex = entry.getValue();
            String rule = reversedMatching.matchedByRule.get(bIndex);
            if (!matchedA.contains(aIndex) && !matchedB.contains(bIndex)) {
                original.sourceAToB.put(aIndex, bIndex);
                original.matchedByRule.put(aIndex, rule);
                matchedA.add(aIndex);
                matchedB.add(bIndex);
            }
        }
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
                if (tranType.isEmpty()) txn.setTranType("D");
                txn.setDebitAmount(debitAmount);
            } else if (creditAmount.compareTo(BigDecimal.ZERO) != 0) {
                txn.setTranAmount(creditAmount);
                if (tranType.isEmpty()) txn.setTranType("C");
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

    private GlMaintenance validateAndLoadGl(Long glId) {
        GlMaintenance gl = entityManager.find(GlMaintenance.class, glId);
        return (gl != null && Boolean.TRUE.equals(gl.getStatus())) ? gl : null;
    }

    private Map<String, Set<Integer>> findDuplicates(List<Map<String, Object>> records, MatchingRuleConfig rule, boolean isSourceA) {
        Map<String, Set<Integer>> duplicatesMap = new HashMap<>();
        for (int i = 0; i < records.size(); i++) {
            String key = buildCompositeKey(records.get(i), rule, isSourceA);
            if (key== null) continue;
            duplicatesMap.computeIfAbsent(key, k -> new HashSet<>()).add(i);
        }
        duplicatesMap.entrySet().removeIf(e -> e.getValue().size() < 2);
        return duplicatesMap;
    }

}
