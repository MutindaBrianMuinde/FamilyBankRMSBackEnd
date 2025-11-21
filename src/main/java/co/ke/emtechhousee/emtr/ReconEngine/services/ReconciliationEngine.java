package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.HelperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ExceptionRecord;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.MatchedPair;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository.MatchingRuleConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.IntStream;



@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationEngine {

    private final MockService dataService;
    private final ReconLockRegistry lockRegistry;
    private final ReconHelperMethods helperMethods;
    private final MatchingRuleConfigRepository matchingRuleConfigRepository;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(rollbackOn = Exception.class)
    public ReconciliationResult executeReconciliation(Long glId, String processingDateStr) throws Exception {
        String lockKey = ReconHelperMethods.buildLockKey(glId, processingDateStr);
        if (!lockRegistry.tryAcquire(lockKey)) {
            throw new IllegalStateException("Reconciliation already running for GL " + glId + " and date " + processingDateStr);
        }
        long totalStartTime = System.currentTimeMillis();

        try {
            log.info("Reconciliation started for GL={}, date={}", glId, processingDateStr);

            Date processingDate = helperMethods.parseProcessingDate(processingDateStr);
            String executionTs = helperMethods.now();

            GlMaintenance gl = validateAndLoadGl(glId);
            if (gl == null) return ReconciliationResult.glNotEligible(glId, processingDateStr);
            if (gl.getProcessType() != GlMaintenance.ProcessType.RECONCILIATION)
                return ReconciliationResult.skippedNotReconGl(glId, gl.getGlName(), processingDateStr);

            long dataFetchStartTime = System.currentTimeMillis();
            List<Transactions> coreRecords = Optional.ofNullable(dataService.getCoreTips(glId, processingDate))
                    .orElse(Collections.emptyList());
            List<Transactions> thirdPartyRecords = Optional.ofNullable(dataService.getThirdPartyTips(glId, processingDate))
                    .orElse(Collections.emptyList());
            long dataFetchEndTime = System.currentTimeMillis();
            long dataFetchTime = dataFetchEndTime - dataFetchStartTime;
            log.info("Data feteched in {} ms", dataFetchTime);

            if (coreRecords.isEmpty() && thirdPartyRecords.isEmpty())
                return ReconciliationResult.noDataFound(glId, gl.getGlName(), processingDateStr);

            List<MatchingRuleConfig> rules = matchingRuleConfigRepository.findActiveRulesByGlOrderByPriorityAsc(glId);
            if (rules.isEmpty()) return ReconciliationResult.noRulesConfigured(gl, processingDateStr, executionTs);

//            MatchingConfig matchingConfig = rules.get(0).getMatchingConfig();

            List<Transactions> sourceARecords = coreRecords;
            List<Transactions> sourceBRecords = thirdPartyRecords;

            long dublicateDetectionStartTime = System.currentTimeMillis();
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
            long dublicateDetectionEndTime = System.currentTimeMillis();
            long dublicateDetectionTime = dublicateDetectionEndTime - dublicateDetectionStartTime;
            log.info("Dublicates detected in {} ms", dublicateDetectionTime);


            long reconStartTime = System.currentTimeMillis();
            MatchResult matchResult = matchRecords(sourceARecords, sourceBRecords, rules);
            long reconEndTime = System.currentTimeMillis();
            long reconTime = reconEndTime - reconStartTime;
            log.info("Recon done in {} ms", reconTime);


            return persistResults(gl, processingDate, processingDateStr, executionTs,
                    sourceARecords, sourceBRecords, matchResult, coreDuplicatesIndices, thirdPartyDuplicatesIndices );

        } finally {
            lockRegistry.release(lockKey);
        }
    }

    private static class MatchResult {
        final Map<Integer, Integer> sourceAToB = new HashMap<>();
        final Map<Integer, String> matchedByRule = new HashMap<>();
    }

    private MatchResult matchRecords(List<Transactions> sourceA, List<Transactions> sourceB, List<MatchingRuleConfig> rules) {
        MatchResult result = new MatchResult();
        Set<Integer> matchedBIndices = new HashSet<>();


        for (MatchingRuleConfig rule : rules) {
            if (result.sourceAToB.size() == sourceA.size()) break;
            validateRuleColumns(rule);
            log.info("Applying rule [priority {}]: {}", rule.getPriority(), rule.getMatchingRuleName());

            Map<String, Integer> lookupB = buildLookup(sourceB, rule, false, matchedBIndices);// Create a map for thirdparty transactions, use that key to look up for same in core.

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

    private Map<String, Integer> buildLookup(List<Transactions> records, MatchingRuleConfig rule, boolean isSourceA, Set<Integer> skipIndices) {
        Map<String, Integer> lookup = new HashMap<>();
        for (int i = 0; i < records.size(); i++) {
            if (skipIndices.contains(i)) continue;
            String key = buildCompositeKey(records.get(i), rule, isSourceA);
            if (key != null) lookup.put(key, i);
        }
        return lookup;
    }

    private String buildCompositeKey(Transactions transaction, MatchingRuleConfig rule, boolean isSourceA) {
        List<String> columns = isSourceA ? rule.getSourceColumns() : rule.getDestinationColumns();
        StringBuilder stringBuilder = new StringBuilder();

        for (String column : columns) {
            Object value = getFieldValue(transaction, column);
            if (value == null) return null;

            String normalized;
            if (helperMethods.isAmountColumn(column)) {
                BigDecimal amount = helperMethods.safeBigDecimal(value);
                if (amount == null) return null;

                BigDecimal tolerance = rule.getTolerance();
                if (tolerance != null && tolerance.compareTo(BigDecimal.ZERO) > 0) {
                    amount = amount.subtract(amount.remainder(tolerance));
                }
                normalized = amount.stripTrailingZeros().toPlainString();
            } else {
                normalized = helperMethods.safeString(value);
                if (normalized == null) return null;
                normalized = normalized.toUpperCase().trim();
            }

            stringBuilder.append(normalized).append("|||");
        }
        return stringBuilder.toString();
    }


    protected ReconciliationResult persistResults(
            GlMaintenance gl,
            Date processingDate,
            String processingDateStr,
            String executionTs,
            List<Transactions> sourceARecords,
            List<Transactions> sourceBRecords,
            MatchResult matchResult,
            Map<String, List<Integer>> coreDuplicatesIndices,
            Map<String, List<Integer>> thirdPartyDuplicatesIndices
    ) {
        long persistenceStartTime = System.currentTimeMillis();
        log.info("Persisting reconciliation results for GL: {}, SourceA records: {}, SourceB records: {}",
                gl.getGlName(), sourceARecords.size(), sourceBRecords.size());
        List<MatchedPair> matchedPairs = new ArrayList<>();
        for (Map.Entry<Integer, Integer> entry : matchResult.sourceAToB.entrySet()) {
            int ai = entry.getKey();
            int bi = entry.getValue();
            String rule = matchResult.matchedByRule.get(ai);

            Transactions aTx = buildMatchedTransaction(sourceARecords.get(ai), gl,"CORE", processingDate, Status.MATCH, rule);
            Transactions bTx = buildMatchedTransaction(sourceBRecords.get(bi), gl,"THIRDPARTY", processingDate, Status.MATCH, rule);

            entityManager.persist(aTx);
            entityManager.persist(bTx);
            matchedPairs.add(MatchedPair.from(aTx, bTx, rule));
        }

        List<ExceptionRecord> exceptions = new ArrayList<>();
        Set<Integer> matchedBIndices = new HashSet<>(matchResult.sourceAToB.values());

        IntStream.range(0, sourceARecords.size())
                .filter(i -> !matchResult.sourceAToB.containsKey(i))
                .forEach(i -> {
                    Transactions exceptionTransaction = buildExceptionTransaction(sourceARecords.get(i), gl,"CORE", processingDate, "No match found in Third party");
                    entityManager.persist(exceptionTransaction);
                    exceptions.add(ExceptionRecord.from(exceptionTransaction,"CORE"));
                });

        IntStream.range(0, sourceBRecords.size())
                .filter(i -> !matchedBIndices.contains(i))
                .forEach(i -> {
                    Transactions exceptionTransaction = buildExceptionTransaction(sourceBRecords.get(i), gl, "THIRDPARTY", processingDate, "No match found in core");
                    entityManager.persist(exceptionTransaction);
                    exceptions.add(ExceptionRecord.from(exceptionTransaction,"THIRDPARTY"));
                });

        entityManager.flush();
        long persistenceEndTime = System.currentTimeMillis();
        long persistenceTime = persistenceEndTime - persistenceStartTime;
        log.info("Results persisted in {} ms", persistenceTime);

        return ReconciliationResult.success(
                gl,
                processingDateStr,
                executionTs,
                sourceARecords.size(),
                sourceBRecords.size(),
                matchResult.sourceAToB.size(),
                exceptions.size(),
                matchedPairs,
                exceptions,
                coreDuplicatesIndices,
                thirdPartyDuplicatesIndices
        );
    }

    private Transactions buildMatchedTransaction(Transactions original, GlMaintenance gl, String side, Date reconDate, Status status, String matchingRule) {
        Transactions matchedTransaction = cloneTransaction(original);
        matchedTransaction.setGlMaintenance(gl);
        matchedTransaction.setSide(side);
        matchedTransaction.setStatus(status);
        matchedTransaction.setReconDate(reconDate);
        matchedTransaction.setMatchDate(new Date());
        matchedTransaction.setDescription(String.format("Matched via rule: %s | Original RRN: %s", matchingRule, original.getRrn()));
        matchedTransaction.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        return matchedTransaction;
    }

    private Transactions buildExceptionTransaction(Transactions original, GlMaintenance gl, String side, Date reconDate, String reason) {
        Transactions exceptionTransaction = cloneTransaction(original);
        exceptionTransaction.setGlMaintenance(gl);
        exceptionTransaction.setSide(side);
        exceptionTransaction.setReconDate(reconDate);
        exceptionTransaction.setStatus(Status.EXCEPTION);
        exceptionTransaction.setDescription(String.format("UNMATCHED: %s | Original RRN: %s", reason, original.getRrn()));
        exceptionTransaction.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        return exceptionTransaction;

    }

    private Transactions cloneTransaction(Transactions original) {
        Transactions clone = new Transactions();
        clone.setRrn(original.getRrn());
        clone.setTranAmount(original.getTranAmount());
        clone.setDebitAmount(original.getDebitAmount());
        clone.setCreditAmount(original.getCreditAmount());
        clone.setFeeAmount(original.getFeeAmount());
        clone.setTranType(original.getTranType());
        clone.setTranId(original.getTranId());
        clone.setTranParticular(original.getTranParticular());
        clone.setTranDate(original.getTranDate());
        clone.setValueDate(original.getValueDate());
        clone.setTranRemarks(original.getTranRemarks());
        clone.setSourceAccount(original.getSourceAccount());
        clone.setDestinationAccount(original.getDestinationAccount());
        clone.setPhoneNumber(original.getPhoneNumber());
        clone.setCardNumber(original.getCardNumber());
        clone.setColumnA(original.getColumnA());
        clone.setColumnB(original.getColumnB());
        clone.setColumnC(original.getColumnC());
        clone.setColumnD(original.getColumnD());
        clone.setColumnE(original.getColumnE());
        clone.setColumnF(original.getColumnF());
        clone.setColumnG(original.getColumnG());
        clone.setColumnH(original.getColumnH());
        clone.setColumnI(original.getColumnI());
        clone.setColumnJ(original.getColumnJ());
        clone.setColumnK(original.getColumnK());
        clone.setColumnL(original.getColumnL());
        clone.setColumnM(original.getColumnM());
        clone.setColumnN(original.getColumnN());
        clone.setColumnO(original.getColumnO());
        clone.setColumnP(original.getColumnP());
        clone.setColumnQ(original.getColumnQ());
        clone.setColumnR(original.getColumnR());
        clone.setColumnS(original.getColumnS());
        clone.setColumnT(original.getColumnT());
        clone.setColumnU(original.getColumnU());
        clone.setColumnV(original.getColumnV());
        clone.setColumnW(original.getColumnW());
        clone.setColumnX(original.getColumnX());
        clone.setColumnY(original.getColumnY());
        clone.setColumnZ(original.getColumnZ());
        return clone;
    }

    private GlMaintenance validateAndLoadGl(Long glId) {
        GlMaintenance gl = entityManager.find(GlMaintenance.class, glId);
        return (gl != null && Boolean.TRUE.equals(gl.getStatus())) ? gl : null;
    }

    private Map<String, Set<Integer>> findDuplicates(List<Transactions> records,
                                                     MatchingRuleConfig rule,
                                                     boolean isSourceA) {
        Map<String, Set<Integer>> duplicatesMap = new HashMap<>();
        for (int i = 0; i < records.size(); i++) {
            String key = buildCompositeKey(records.get(i), rule, isSourceA);
            if (key == null) continue;
            duplicatesMap.computeIfAbsent(key, k -> new HashSet<>()).add(i);
        }
        duplicatesMap.entrySet().removeIf(e -> e.getValue().size() < 2);
        return duplicatesMap;
    }

    private Object getFieldValue(Transactions transaction, String fieldName) {
        try {
            return switch (fieldName.toLowerCase()) {
                case "rrn" -> transaction.getRrn();
                case "tranamount" -> transaction.getTranAmount();
                case "debitamount" -> transaction.getDebitAmount();
                case "creditamount" -> transaction.getCreditAmount();
                case "trantype" -> transaction.getTranType();
                case "tranid" -> transaction.getTranId();
                case "trandate" -> transaction.getTranDate();
                case "valuedate" -> transaction.getValueDate();
                case "sourceaccount" -> transaction.getSourceAccount();
                case "destinationaccount" -> transaction.getDestinationAccount();
                case "phonenumber" -> transaction.getPhoneNumber();
                case "cardnumber" -> transaction.getCardNumber();
                case "tranremarks" -> transaction.getTranRemarks();
                default -> {
                    if (fieldName.toLowerCase().startsWith("column")) {
                        yield getDynamicColumnValue(transaction, fieldName);
                    }
                    yield null;
                }
            };
        } catch (Exception e) {
            log.warn("Error accessing field {}: {}", fieldName, e.getMessage());
            return null;
        }
    }

    private Object getDynamicColumnValue(Transactions transaction, String fieldName) {
        try {
            Field field = Transactions.class.getDeclaredField(fieldName.toLowerCase());
            field.setAccessible(true);
            return field.get(transaction);
        }  catch (Exception e) {
            return switch (fieldName.toUpperCase()) {
                case "COLUMNA" -> transaction.getColumnA();
                case "COLUMNB" -> transaction.getColumnB();
                case "COLUMNC" -> transaction.getColumnC();
                case "COLUMND" -> transaction.getColumnD();
                case "COLUMNE" -> transaction.getColumnE();
                case "COLUMNF" -> transaction.getColumnF();
                case "COLUMNG" -> transaction.getColumnG();
                case "COLUMNH" -> transaction.getColumnH();
                case "COLUMNI" -> transaction.getColumnI();
                case "COLUMNJ" -> transaction.getColumnJ();
                case "COLUMNK" -> transaction.getColumnK();
                case "COLUMNL" -> transaction.getColumnL();
                case "COLUMNM" -> transaction.getColumnM();
                case "COLUMNN" -> transaction.getColumnN();
                case "COLUMNO" -> transaction.getColumnO();
                case "COLUMNP" -> transaction.getColumnP();
                case "COLUMNQ" -> transaction.getColumnQ();
                case "COLUMNR" -> transaction.getColumnR();
                case "COLUMNS" -> transaction.getColumnS();
                case "COLUMNT" -> transaction.getColumnT();
                case "COLUMNU" -> transaction.getColumnU();
                case "COLUMNV" -> transaction.getColumnV();
                case "COLUMNW" -> transaction.getColumnW();
                case "COLUMNX" -> transaction.getColumnX();
                case "COLUMNY" -> transaction.getColumnY();
                case "COLUMNZ" -> transaction.getColumnZ();
                default -> null;
            };
        }
    }

    private void validateRuleColumns(MatchingRuleConfig ruleConfig) {
        List<String> sourceColumns =  ruleConfig.getSourceColumns();
        List<String> destinationColumns =  ruleConfig.getDestinationColumns();
        if (sourceColumns.size() != destinationColumns.size()) {
            throw new ResourceValidationException(
                    String.format("Rule '%s': Source columns count (%d) must match destination columns count (%d)",
                            ruleConfig.getMatchingRuleName(), sourceColumns.size(), destinationColumns.size())
            );
        }

        log.info("Rule '{}' column mapping:", ruleConfig.getMatchingRuleName());
        for (int i = 0; i < sourceColumns.size(); i++) {
            log.info("  {} <-> {}", sourceColumns.get(i), destinationColumns.get(i));
        }
    }

}
