package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.HelperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ExceptionRecord;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.MatchedPair;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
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
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationEngine {

    private final MockService dataService;
    private final ReconLockRegistry lockRegistry;
    private final ReconHelperMethods helperMethods;
    private final MatchingRuleConfigRepository matchingRuleConfigRepository;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final GlMaintenanceRepository glMaintenanceRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(rollbackOn = Exception.class)
    public ReconciliationResult executeReconciliation(Long moduleTypeId, String processingDateStr) throws Exception {
        String lockKey = ReconHelperMethods.buildLockKey(moduleTypeId, processingDateStr);
        if (!lockRegistry.tryAcquire(lockKey)) {
            throw new IllegalStateException("Reconciliation already running for Module " + moduleTypeId + " and date " + processingDateStr);
        }

        try {
            log.info("Reconciliation started for module={}, date={}", moduleTypeId, processingDateStr);

            Date processingDate = helperMethods.parseProcessingDate(processingDateStr);
            String executionTs = helperMethods.now();

            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
            if (gls.isEmpty()) {
                return ReconciliationResult.noGlsUnderModule(moduleTypeId, processingDateStr);
            }
            log.info("Found {} GLs under this module: {}", gls.size(), gls.stream().map(GlMaintenance::getGlName).collect(Collectors.toList()));

            List<ReconciliationResult> individualResults = new ArrayList<>();
            int totalCoreRecords = 0;
            int totalThirdPartyRecords = 0;
            int totalMatched = 0;
            int totalExceptions = 0;
            List<MatchedPair> allMatchedPairs = new ArrayList<>();
            List<ExceptionRecord> allExceptions = new ArrayList<>();
            Map<String, List<Integer>> allCoreDuplicates = new HashMap<>();
            Map<String, List<Integer>> allThirdPartyDuplicates = new HashMap<>();

            for (GlMaintenance gl: gls) {
                log.info("Processing GL: {}", gl.getGlName());

                try{
                    ReconciliationResult glResult = reconcile(gl, processingDate, processingDateStr, executionTs);
                    individualResults.add(glResult);

                    totalCoreRecords += glResult.getTotalCoreRecords();
                    totalThirdPartyRecords += glResult.getTotalThirdPartyRecords();
                    totalMatched += glResult.getMatchedCount();
                    totalExceptions += glResult.getExceptionCount();
                    allMatchedPairs.addAll(glResult.getMatchedPairs());
                    allExceptions.addAll(glResult.getExceptions());

                    if (glResult.getDuplicateCoreIndices() != null) {
                        glResult.getDuplicateCoreIndices().forEach((key, value) -> allCoreDuplicates.put(gl.getGlName() + "::" + key, value));
                    }

                } catch (Exception e) {
                    ReconciliationResult failedRecon = ReconciliationResult.glReconciliationFailed(gl, processingDateStr, e.getMessage());
                    individualResults.add(failedRecon);
                }
            }


            return ReconciliationResult.moduleSuccess(
                    moduleTypeId,
                    processingDateStr,
                    executionTs,
                    gls.size(),
                    totalCoreRecords,
                    totalThirdPartyRecords,
                    totalMatched,
                    totalExceptions,
                    allMatchedPairs,
                    allExceptions,
                    allCoreDuplicates,
                    allThirdPartyDuplicates,
                    individualResults
            );

        } finally {
            lockRegistry.release(lockKey);
        }

    }

    private  ReconciliationResult reconcile(GlMaintenance gl, Date processingDate, String processingDateStr, String executionTs){

        GlMaintenance loadGl = validateAndLoadGl(gl.getId());
        if (loadGl == null) {return ReconciliationResult.glNotEligible(gl.getId(), processingDateStr);}
        if (gl.getProcessType() != GlMaintenance.ProcessType.RECONCILIATION) {
            return ReconciliationResult.skippedNotReconGl(gl.getId(), gl.getGlName(), processingDateStr);
        }

        long dataFetchStartTime = System.currentTimeMillis();
        List<Transactions> sourceARecords = Optional.ofNullable(dataService.getCoreTips(gl.getId(), processingDate))
                .orElse(Collections.emptyList());
        List<Transactions> sourceBRecords = Optional.ofNullable(dataService.getThirdPartyTips(gl.getId(), processingDate))
                .orElse(Collections.emptyList());
        long dataFetchEndTime = System.currentTimeMillis();
        long dataFetchTime = dataFetchEndTime - dataFetchStartTime;
        log.info("Data feteched in {} ms", dataFetchTime);

        if (sourceARecords.isEmpty() && sourceBRecords.isEmpty()) {
            return ReconciliationResult.noDataFound(gl.getId(), gl.getGlName(), processingDateStr);
        }

        List<MatchingRuleConfig> rules = matchingRuleConfigRepository.findActiveRulesByGlOrderByPriorityAsc(gl.getId());
        if (rules.isEmpty()) return ReconciliationResult.noRulesConfigured(gl, processingDateStr, executionTs);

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

        MatchResult matchResult = matchRecords(sourceARecords, sourceBRecords, rules, gl);
        return persistResults(gl, processingDate, processingDateStr, executionTs,
                sourceARecords, sourceBRecords, matchResult, coreDuplicatesIndices, thirdPartyDuplicatesIndices);

    }

    private static class MatchResult {
        final Map<Integer, Integer> sourceAToB = new HashMap<>();
        final Map<Integer, String> matchedByRule = new HashMap<>();
    }

    private MatchResult matchRecords(List<Transactions> sourceA, List<Transactions> sourceB, List<MatchingRuleConfig> rules, GlMaintenance glMaintenance) {
        MatchResult result = new MatchResult();
        Set<Integer> matchedBIndices = new HashSet<>();


        for (MatchingRuleConfig rule : rules) {
            if (result.sourceAToB.size() == sourceA.size()) break;
            validateRuleColumns(rule);
            log.info("Applying rule [priority {}]: {}", rule.getPriority(), rule.getMatchingRuleName());

            Map<String, List<Integer>> lookupB = buildLookup(sourceB, rule, false, matchedBIndices);// Create a map for thirdparty transactions, use that key to look up for same in core.

            for (int ai = 0; ai < sourceA.size(); ai++) {
                if (result.sourceAToB.containsKey(ai)) continue;
                String key = buildCompositeKey(sourceA.get(ai), rule, true);
                if (key == null) continue;

                List<Integer> potentialMatches = lookupB.get(key);
                if (potentialMatches == null) continue;

                for(Integer bi : potentialMatches) {
                    if (matchedBIndices.contains(bi)) continue;

                    if (isWithinTolerance(sourceA.get(ai), sourceB.get(bi), rule, glMaintenance)) {
                        result.sourceAToB.put(ai, bi);
                        result.matchedByRule.put(ai, rule.getMatchingRuleName());
                        matchedBIndices.add(bi);
                        break;
                    }
                }

            }
        }
        return result;
    }

    private Map<String, List<Integer>> buildLookup(List<Transactions> records, MatchingRuleConfig rule, boolean isSourceA, Set<Integer> skipIndices) {
        Map<String, List<Integer>> lookup = new HashMap<>();
        for (int i = 0; i < records.size(); i++) {
            if (skipIndices.contains(i)) continue;
            String key = buildCompositeKey(records.get(i), rule, isSourceA);
            if (key != null) {
                lookup.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
            }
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

    private boolean isWithinTolerance(Transactions transaction1, Transactions transaction2, MatchingRuleConfig rule, GlMaintenance glMaintenance) {
        BigDecimal tolerance = rule.getTolerance() != null ? rule.getTolerance() : glMaintenance.getTolerance();
        if (tolerance == null || tolerance.compareTo(BigDecimal.ZERO) <= 0) return true;

        List<String> sourceColumns = rule.getSourceColumns();
        List<String> destinationColumns = rule.getDestinationColumns();
        for (int i = 0; i < sourceColumns.size(); i++) {
            String sourceColumn = sourceColumns.get(i);
            String destinationColumn = destinationColumns.get(i);

            if(helperMethods.isAmountColumn(sourceColumn)) {
                BigDecimal amount1 = helperMethods.safeBigDecimal(getFieldValue(transaction1, sourceColumn));
                BigDecimal amount2 = helperMethods.safeBigDecimal(getFieldValue(transaction2, destinationColumn));
                if (amount1 == null || amount2 == null) return false;
                BigDecimal difference = amount1.subtract(amount2).abs();
                if (difference.compareTo(tolerance) > 0) {
                    return false;
                }
            }

        }
        return true;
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
        List<Transactions> transactionsToPersist = new ArrayList<>();

        int BATCH_SIZE = 10000;
        for (Map.Entry<Integer, Integer> entry : matchResult.sourceAToB.entrySet()) {
            int ai = entry.getKey();
            int bi = entry.getValue();
            String rule = matchResult.matchedByRule.get(ai);

            Transactions aTx = sourceARecords.get(ai);
            Transactions bTx = sourceBRecords.get(bi);

            buildMatchedTransaction(aTx, gl,"CORE", processingDate, Status.MATCH, rule);
            buildMatchedTransaction(bTx, gl,"THIRDPARTY", processingDate, Status.MATCH, rule);

            transactionsToPersist.add(aTx);
            transactionsToPersist.add(bTx);
            matchedPairs.add(MatchedPair.from(aTx, bTx, rule));

            if (transactionsToPersist.size() >= BATCH_SIZE) {
                saveBatchTransactions(transactionsToPersist);
                transactionsToPersist.clear();
            }
        }

        List<ExceptionRecord> exceptions = new ArrayList<>();
        Set<Integer> matchedBIndices = new HashSet<>(matchResult.sourceAToB.values());

        for (int i = 0; i < sourceARecords.size(); i++) {
            if (!matchResult.sourceAToB.containsKey(i)) {
                Transactions exceptionTransaction = sourceARecords.get(i);
                buildExceptionTransaction(exceptionTransaction, gl, "CORE", processingDate, "No match in Third party");

                transactionsToPersist.add(exceptionTransaction);
                exceptions.add(ExceptionRecord.from(exceptionTransaction, "CORE"));

                if (transactionsToPersist.size() >= BATCH_SIZE) {
                    saveBatchTransactions(transactionsToPersist);
                    transactionsToPersist.clear();
                }
            }
        }

        for (int i = 0; i < sourceBRecords.size(); i++) {
            if (!matchedBIndices.contains(i)) {
                Transactions exceptionTransaction = sourceBRecords.get(i);
                buildExceptionTransaction(exceptionTransaction, gl, "THIRDPARTY", processingDate, "No match in Core");

                transactionsToPersist.add(exceptionTransaction);
                exceptions.add(ExceptionRecord.from(exceptionTransaction, "THIRDPARTY"));

                if (transactionsToPersist.size() >= BATCH_SIZE) {
                    saveBatchTransactions(transactionsToPersist);
                    transactionsToPersist.clear();
                }
            }
        }

        if (!transactionsToPersist.isEmpty()) {
            saveBatchTransactions(transactionsToPersist);
        }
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

    private void saveBatchTransactions(List<Transactions> transactions) {
        if (transactions.isEmpty()) return;
        for (Transactions transaction : transactions) {
            entityManager.persist(transaction);
        }
        entityManager.flush();
        entityManager.clear();
    }

    private void buildMatchedTransaction(Transactions original, GlMaintenance gl, String side, Date reconDate, Status status, String matchingRule) {
        original.setGlMaintenance(gl);
        original.setSide(side);
        original.setStatus(status);
        original.setReconDate(reconDate);
        original.setMatchDate(new Date());
        original.setDescription(String.format("Matched via rule: %s | Original RRN: %s", matchingRule, original.getRrn()));
        original.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
    }

    private void buildExceptionTransaction(Transactions original, GlMaintenance gl, String side, Date reconDate, String reason) {
        original.setGlMaintenance(gl);
        original.setSide(side);
        original.setReconDate(reconDate);
        original.setStatus(Status.EXCEPTION);
        original.setDescription(String.format("UNMATCHED: %s | Original RRN: %s", reason, original.getRrn()));
        original.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());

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
