package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ExceptionRecord;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.MatchedPair;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository.MatchingRuleConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service.ReconStatusService;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.Getter;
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

    private final ReconLockRegistry lockRegistry;
    private final ReconHelperMethods helperMethods;
    private final MatchingRuleConfigRepository matchingRuleConfigRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final AuditTrailProvider audit;
    private final ReconStatusService reconStatusService;
    private final ReconMgtService reconMgtService;
    private final ReconMgtRepo reconMgtRepo;
    private final VarianceTracking varianceTracking;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(rollbackOn = Exception.class)
    public ReconciliationResult executeReconciliation(Long moduleTypeId, String processingDateStr) throws Exception {
        long executionStartTime = System.currentTimeMillis();
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow();
        String lockKey = ReconHelperMethods.buildLockKey(moduleTypeId, processingDateStr);
        if (!lockRegistry.tryAcquire(lockKey)) {
            throw new IllegalStateException("Reconciliation already running for Module " + moduleTypeId + " and date " + processingDateStr);
        }

        List<GlMaintenance> validatedGls = null;
        Date processingDate = null;
        boolean reconciliationSuccess = false;
        try {
            log.info("Reconciliation started for module={}, date={}", moduleTypeId, processingDateStr);


            String executionTs = helperMethods.now();
            processingDate = helperMethods.parseProcessingDate(processingDateStr);

            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
            if (gls.isEmpty()) {
                return ReconciliationResult.noGlsUnderModule(moduleTypeId, processingDateStr);
            }
            log.info("Found {} GLs under this module: {}", gls.size(), gls.stream().map(GlMaintenance::getGlName).collect(Collectors.toList()));

            List<MatchingRuleConfig> rules = matchingRuleConfigRepository.findActiveRulesByModuleTypeOrderByPriorityAsc(moduleTypeId);
            if (rules.isEmpty()) {
                long executionEndTime = System.currentTimeMillis();
                long executionDuration = executionEndTime - executionStartTime;
                for (GlMaintenance gl : gls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, "No rules configured", gl.getReconType());
                }
                return ReconciliationResult.noRulesConfigured(moduleTypeId,processingDateStr, executionTs);
            }
            log.info("Found {} GLs and {} rules for module", gls.size(), rules.size());

            validatedGls = new ArrayList<>();
            for (GlMaintenance gl : gls) {
                    Optional<ReconMgt> existingRecon = reconMgtRepo.findByGlMaintenanceAndReconDate(gl, processingDate);
                    if (existingRecon.isPresent() && Boolean.TRUE.equals(existingRecon.get().getStatus())) {
                        return ReconciliationResult.alreadyReconciled(gl, processingDateStr, "Reconciliation for GL " + gl.getGlName() + " has already been done for date " + processingDateStr);
                    }
                GlMaintenance validatedGl = validateAndLoadGl(gl.getId(), moduleType);
                if (validatedGl == null) {
                    long executionEndTime = System.currentTimeMillis();
                    long executionDuration = executionEndTime - executionStartTime;
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, "GL not eligible", gl.getReconType());
                    return ReconciliationResult.glNotEligible(gl.getId(), processingDateStr);
                }
                validatedGls.add(validatedGl);
            }

            List<Transactions> allCoreRecords = new ArrayList<>();
            List<Transactions> allThirdPartyRecords = new ArrayList<>();
            Map<Integer, GlMaintenance> coreGlMap = new HashMap<>();
            Map<Integer, GlMaintenance> thirdPartyGlMap = new HashMap<>();

            boolean isCoreCombined = Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles());
            boolean isThirdPartyCombined = Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles());

            helperMethods.getRecords(validatedGls, processingDate, allCoreRecords, allThirdPartyRecords, coreGlMap, thirdPartyGlMap, isCoreCombined, isThirdPartyCombined, moduleTypeId);
            if (allCoreRecords.isEmpty() && allThirdPartyRecords.isEmpty()) {
                reconciliationSuccess = true;
                long executionEndTime = System.currentTimeMillis();
                long executionDuration = executionEndTime - executionStartTime;
                for (GlMaintenance gl : validatedGls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, true, "No data found", gl.getReconType());
                }
                return ReconciliationResult.noDataFound(moduleTypeId, processingDateStr);
            }

            log.info("Total data - Core: {}, ThirdParty: {}", allCoreRecords.size(), allThirdPartyRecords.size());
            try{
                ReconciliationResult result = reconcile(moduleType, gls, allCoreRecords, allThirdPartyRecords, coreGlMap, thirdPartyGlMap, rules, processingDate, processingDateStr, executionTs);
                reconciliationSuccess = true;
                return result;
            } catch (Exception e) {
                reconciliationSuccess = false;
                audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.FAILED, Map.of("Initiating recociliation date " + processingDateStr + " For Module" , moduleType.getModuleName()), "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());
                return ReconciliationResult.glReconciliationFailed(validatedGls.get(0), processingDateStr, "Engine failed... " /*+ e.getMessage()*/);
            }

        } finally {
            long executionEndTime = System.currentTimeMillis();
            long executionDuration = executionEndTime - executionStartTime;
            if (processingDate != null && validatedGls != null && !validatedGls.isEmpty()){
                for (GlMaintenance gl: validatedGls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, reconciliationSuccess, reconciliationSuccess ? "Success" : "Failed", gl.getReconType());
                }
            }
            varianceTracking.cleanUp();
            lockRegistry.release(lockKey);
        }

    }

    private  ReconciliationResult reconcile(ModuleType moduleType,
                                            List<GlMaintenance> gls,
                                            List<Transactions> allCoreRecords,
                                            List<Transactions> allThirdPartyRecords,
                                            Map<Integer, GlMaintenance> coreGlMap,
                                            Map<Integer, GlMaintenance> thirdPartyGlMap,
                                            List<MatchingRuleConfig> rules,
                                            Date processingDate,
                                            String processingDateStr,
                                            String executionTs) {
        for (GlMaintenance gl : gls) {
            varianceTracking.trackPerGl(gl);
        }
        boolean hasManyToManyMatching = Boolean.TRUE.equals(moduleType.getHasManyToManyMatching());
        boolean glNumberMatchWithStatementAccount = Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount());
        long duplicateDetectionStartTime = System.currentTimeMillis();
        Map<MatchingRuleConfig, Map<String, Set<Integer>>> sourceADuplicates = new HashMap<>();
        Map<MatchingRuleConfig, Map<String, Set<Integer>>> sourceBDuplicates = new HashMap<>();

        for (MatchingRuleConfig ruleConfig : rules) {
            sourceADuplicates.put(ruleConfig, findDuplicates(allCoreRecords, ruleConfig, true));
            sourceBDuplicates.put(ruleConfig, findDuplicates(allThirdPartyRecords, ruleConfig, false));
        }
        Map<String, List<Integer>> coreDuplicateIndices = new HashMap<>();
        sourceADuplicates.values().forEach(ruleMap -> ruleMap.forEach((compositeKey, duplicateIndices) -> coreDuplicateIndices.computeIfAbsent(compositeKey, k -> new ArrayList<>()).addAll(duplicateIndices)));
        Map<String, List<Integer>> thirdPartyDuplicateIndices = new HashMap<>();
        sourceBDuplicates.values().forEach(ruleMap -> ruleMap.forEach((compositeKey, duplicateIndices) -> thirdPartyDuplicateIndices.computeIfAbsent(compositeKey, k -> new ArrayList<>()).addAll(duplicateIndices)));
        long duplicateDetectionEndTime = System.currentTimeMillis();
        log.info("Duplicates detected in {} ms", duplicateDetectionEndTime - duplicateDetectionStartTime);

        MatchResult matchResult;
        if(hasManyToManyMatching) {
            matchResult = processManyToMany(allCoreRecords, allThirdPartyRecords, rules, coreGlMap, thirdPartyGlMap, coreDuplicateIndices, thirdPartyDuplicateIndices, glNumberMatchWithStatementAccount, processingDate);
        } else {
            matchResult = matchRecords(allCoreRecords, allThirdPartyRecords, rules, coreGlMap, thirdPartyGlMap, glNumberMatchWithStatementAccount, processingDate);
        }
        keepVariance(matchResult, allCoreRecords, allThirdPartyRecords, coreGlMap,thirdPartyGlMap);
        audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.SUCCESS, Map.of("Initiating recociliation date " + processingDateStr + " For Module" , moduleType.getModuleName()), "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());

        return persistResults(moduleType, gls, allCoreRecords, allThirdPartyRecords, coreGlMap, thirdPartyGlMap, matchResult, processingDate, processingDateStr, executionTs, coreDuplicateIndices, thirdPartyDuplicateIndices);

    }

    private MatchResult processManyToMany(List<Transactions> sourceA, List<Transactions> sourceB, List<MatchingRuleConfig> rules, Map<Integer, GlMaintenance> coreGlMap, Map<Integer, GlMaintenance> thirdPartyGlMap, Map<String, List<Integer>> coreDuplicateIndices, Map<String, List<Integer>> thirdPartyDuplicateIndices, boolean glNumberMatchWithStatementAccount, Date processingDate) {
        Set<Integer> coreDuplicates = findDuplicates(coreDuplicateIndices);// Get duplicates to exclude them
        Set<Integer> thirdPartyDuplicates = findDuplicates(thirdPartyDuplicateIndices);
        MatchResult normalResult = matchRecords(sourceA, sourceB, rules, coreGlMap, thirdPartyGlMap, coreDuplicates, thirdPartyDuplicates);// perform matching without the duplicates
        Set<Integer> matchedAIndices = new HashSet<>(normalResult.sourceAToB.keySet()); // Collect the unmatched indices after matching
        Set<Integer> matchedBIndices = new HashSet<>(normalResult.sourceAToB.values());

        // Build maps(exceptions plus duplicates)
        Map<String, List<Transactions>> coreCombinedMap = buildRrnMap(sourceA, matchedAIndices, coreDuplicates);
        Map<String, List<Transactions>> thirdPartyCombinedMap = buildRrnMap(sourceB, matchedBIndices, thirdPartyDuplicates);

        BigDecimal tolerance = BigDecimal.ZERO;
        if(!rules.isEmpty()) {
            MatchingRuleConfig ruleConfig = rules.get(0);
            tolerance = ruleConfig.getTolerance() != null ? ruleConfig.getTolerance() : coreGlMap.isEmpty() ? BigDecimal.ZERO : coreGlMap.values().iterator().next().getTolerance();
        }

        // Find many to many matches
        MatchResult manyToManyResult = findManyToManyMatches(coreCombinedMap, thirdPartyCombinedMap, sourceA, sourceB, coreGlMap, thirdPartyGlMap, glNumberMatchWithStatementAccount, processingDate, tolerance);
        return combineMatchResults(normalResult, manyToManyResult);

    }

    private static class MatchResult {
        final Map<Integer, Integer> sourceAToB = new HashMap<>();
        final Map<Integer, String> matchedByRule = new HashMap<>();
        final Map<Integer, GlMaintenance> coreGlMap = new HashMap<>();
        final Map<Integer, GlMaintenance> thirdPartyGlMap = new HashMap<>();
    }

    @Getter
    public static class GlStatistics {
        private int matches = 0;
        private int exceptions = 0;
        public void incrementMatches() { this.matches++; }
        public void incrementExceptions() { this.exceptions++; }
    }

    private Set<Integer>  findDuplicates(Map<String, List<Integer>> duplicateIndices){
        Set<Integer> allIndices = new HashSet<>();
        duplicateIndices.values().forEach(allIndices::addAll);
        return allIndices;
    }

    private MatchResult matchRecords(List<Transactions> sourceA, List<Transactions> sourceB, List<MatchingRuleConfig> rules, Map<Integer, GlMaintenance> coreGlMap, Map<Integer, GlMaintenance> thirdPartyGlMap, boolean glNumberMatchWithStatementAccount, Date processingDate) {
        MatchResult result = new MatchResult();
        Set<Integer> matchedBIndices = new HashSet<>();


        for (MatchingRuleConfig rule : rules) {
            if (result.sourceAToB.size() == sourceA.size()) break;
            validateRuleColumns(rule);
            log.info("Applying rules [priority {}]: {}", rule.getPriority(), rule.getMatchingRuleName());

            Map<String, List<Integer>> lookupB = buildLookup(sourceB, rule, matchedBIndices);// Create a map for thirdparty transactions, use that key to look up for same in core.

            for (int ai = 0; ai < sourceA.size(); ai++) {
                if (result.sourceAToB.containsKey(ai)) continue;
                String key = buildCompositeKey(sourceA.get(ai), rule, true);
                if (key == null) continue;

                List<Integer> potentialMatches = lookupB.get(key);
                if (potentialMatches == null) continue;

                for(Integer bi : potentialMatches) {
                    if (matchedBIndices.contains(bi)) continue;

                    GlMaintenance coreGl = coreGlMap.get(ai);
                    GlMaintenance thirdPartyGl = thirdPartyGlMap.get(bi);
                    BigDecimal tolerance = rule.getTolerance() != null ? rule.getTolerance() : coreGl.getTolerance();

                    if (isWithinTolerance(sourceA.get(ai), sourceB.get(bi), rule, tolerance)) {
                        if (glNumberMatchWithStatementAccount) {
                            ReconHelperMethods.Validator validCheck = helperMethods.validator(sourceA.get(ai), sourceB.get(bi), coreGl, thirdPartyGl);
                            if (!validCheck.isValid()) {
                                sourceA.get(ai).setStatus("Exception");
                                sourceA.get(ai).setExceptionReason("Wrong Account Completion");
                                sourceA.get(ai).setDescription("MATCHED BUT WRONG ACCOUNT: " + validCheck.errorDescription());
                                sourceA.get(ai).setGlMaintenance(coreGl);
                                sourceA.get(ai).setSource(SourceType.SOURCE);
                                sourceA.get(ai).setReconDate(processingDate);
                                sourceB.get(bi).setStatus("Exception");
                                sourceB.get(bi).setExceptionReason("Wrong Account Completion");
                                sourceB.get(bi).setDescription("MATCHED BUT WRONG ACCOUNT: " + validCheck.errorDescription());
                                sourceB.get(bi).setGlMaintenance(thirdPartyGl);
                                sourceB.get(bi).setSource(SourceType.DESTINATION);
                                sourceB.get(bi).setReconDate(processingDate);
                                continue;
                            }
                        }
                        result.sourceAToB.put(ai, bi);
                        result.matchedByRule.put(ai, rule.getMatchingRuleName());
                        result.coreGlMap.put(ai, coreGl);
                        result.thirdPartyGlMap.put(bi, thirdPartyGl);
                        matchedBIndices.add(bi);
                        break;
                    }
                }

            }
        }
        return result;
    }

    private MatchResult matchRecords(List<Transactions> sourceA, List<Transactions> sourceB, List<MatchingRuleConfig> rules, Map<Integer, GlMaintenance> coreGlMap, Map<Integer, GlMaintenance> thirdPartyGlMap, Set<Integer> coreDuplicates, Set<Integer> thirdPartyDuplicates) {
        MatchResult result = new MatchResult();
        Set<Integer> matchedBIndices = new HashSet<>();
        for (MatchingRuleConfig rule : rules) {
            if (result.sourceAToB.size() == sourceA.size()) break;
            validateRuleColumns(rule);
            log.info("Applying rule [priority {}]: {}", rule.getPriority(), rule.getMatchingRuleName());
            Map<String, List<Integer>> lookupB = buildNonDuplicatesLookUp(sourceB, rule, matchedBIndices, thirdPartyDuplicates);
            for (int ai = 0; ai < sourceA.size(); ai++) {
                if (result.sourceAToB.containsKey(ai) || coreDuplicates.contains(ai)) continue;
                String key = buildCompositeKey(sourceA.get(ai), rule, true);
                if (key == null) continue;
                List<Integer> potentialMatches = lookupB.get(key);
                if (potentialMatches == null) continue;
                for(Integer bi : potentialMatches) {
                    if (matchedBIndices.contains(bi)) continue;
                    GlMaintenance coreGl = coreGlMap.get(ai);
                    GlMaintenance thirdPartyGl = thirdPartyGlMap.get(bi);
                    BigDecimal tolerance = rule.getTolerance() != null ? rule.getTolerance() : coreGl.getTolerance();
                    if (isWithinTolerance(sourceA.get(ai), sourceB.get(bi), rule, tolerance)) {
                        if (coreGl != null && sourceA.get(ai).getTranAmount() != null && sourceA.get(ai).getTranType() != null) {
                            varianceTracking.recordMatchedTxn(coreGl, sourceA.get(ai).getTranType(), sourceA.get(ai).getTranAmount());
                        }
                        if (thirdPartyGl != null && sourceB.get(bi).getTranAmount() != null && sourceB.get(bi).getTranType() != null) {
                            varianceTracking.recordMatchedTxn(thirdPartyGl, sourceB.get(bi).getTranType(), sourceB.get(bi).getTranAmount());
                        }
                        result.sourceAToB.put(ai, bi);
                        result.matchedByRule.put(ai, rule.getMatchingRuleName());
                        result.coreGlMap.put(ai, coreGl);
                        result.thirdPartyGlMap.put(bi, thirdPartyGl);
                        matchedBIndices.add(bi);
                        break;
                    }
                }
            }
        }
        return result;
    }

    private Map<String, List<Integer>> buildNonDuplicatesLookUp(List<Transactions> records, MatchingRuleConfig rule, Set<Integer> skipIndices, Set<Integer> duplicates) {
        Map<String, List<Integer>> lookup = new HashMap<>();
        for (int i = 0; i < records.size(); i++) {
            //Only skip if already matched or is duplicate
            if (skipIndices.contains(i) || duplicates.contains(i)) continue;
            String key = buildCompositeKey(records.get(i), rule, false);
            if (key != null) {
                lookup.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
            }
        }
        return lookup;
    }

    private Map<String, List<Transactions>> buildRrnMap(List<Transactions> records, Set<Integer> matchedIndices, Set<Integer> duplicateIndices) {
        Map<String, List<Transactions>> rrnMap = new HashMap<>();
        for (int i = 0; i < records.size(); i++) {
            boolean isUnmatched = !matchedIndices.contains(i);
            boolean isDuplicate = duplicateIndices.contains(i);

            if ((isUnmatched || isDuplicate) && records.get(i).getRrn() != null)  {
                String rrn =  records.get(i).getRrn().trim();
                rrnMap.computeIfAbsent(rrn, k -> new ArrayList<>()).add(records.get(i));
            }
        }

        return rrnMap;
    }

    private Map<String, List<Integer>> buildLookup(List<Transactions> records, MatchingRuleConfig rule, Set<Integer> skipIndices) {
        Map<String, List<Integer>> lookup = new HashMap<>();
        for (int i = 0; i < records.size(); i++) {
            if (skipIndices.contains(i)) continue;
            String key = buildCompositeKey(records.get(i), rule, false);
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

                List<String>sourceTranTypes = rule.getSourceColumnsTranType();
                List<String>destinationTranTypes = rule.getDestinationColumnsTranType();
                if ((isSourceA && sourceTranTypes != null && sourceTranTypes.contains(normalized)) || (!isSourceA && destinationTranTypes != null && destinationTranTypes.contains(normalized))) {
                    normalized = normalizeTranType(normalized, isSourceA, rule);
                }
            }

            stringBuilder.append(normalized).append("|||");
        }
        return stringBuilder.toString();
    }

    private boolean isWithinTolerance(Transactions transaction1, Transactions transaction2, MatchingRuleConfig rule, BigDecimal tolerance) {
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
            ModuleType moduleType,
            List<GlMaintenance> gls,
            List<Transactions> allCoreRecords,
            List<Transactions> allThirdPartyRecords,
            Map<Integer, GlMaintenance> coreGlMap,
            Map<Integer, GlMaintenance> thirdPartyGlMap,
            MatchResult matchResult,
            Date processingDate,
            String processingDateStr,
            String executionTs,
            Map<String, List<Integer>> coreDuplicatesIndices,
            Map<String, List<Integer>> thirdPartyDuplicatesIndices
    ) {
        long persistenceStartTime = System.currentTimeMillis();
        log.info("Persisting cross-GL reconciliation results for module: {}", moduleType.getModuleName());
        List<MatchedPair> matchedPairs = new ArrayList<>();
        List<Transactions> transactionsToPersist = new ArrayList<>();
        List<ExceptionRecord> coreExceptions = new ArrayList<>();
        List<ExceptionRecord> thirdPartyExceptions = new ArrayList<>();

        Map<Long, GlStatistics> glStats = new HashMap<>();
        gls.forEach(gl -> glStats.put(gl.getId(), new GlStatistics()));

        List<Transactions> unmatchedCore = new ArrayList<>();
        List<Transactions> unmatchedThirdParty = new ArrayList<>();
        Set<Integer> matchedBIndices = new HashSet<>(matchResult.sourceAToB.values());

        for (int i = 0; i < allCoreRecords.size(); i++) {
            if (!matchResult.sourceAToB.containsKey(i)){
                unmatchedCore.add(allCoreRecords.get(i));
            }
        }

        for (int i = 0; i <allThirdPartyRecords.size(); i++) {
            if (!matchedBIndices.contains(i)){
                unmatchedThirdParty.add(allThirdPartyRecords.get(i));
            }
        }

        if (!unmatchedCore.isEmpty() || !unmatchedThirdParty.isEmpty()) {
            reconStatusService.classifyRecords(unmatchedCore, unmatchedThirdParty, moduleType.getId());
        }

        int BATCH_SIZE = 10000;
        for (Map.Entry<Integer, Integer> entry : matchResult.sourceAToB.entrySet()) {
            int ai = entry.getKey();
            int bi = entry.getValue(); // get to know which Gl each core transaction and thirdparty transaction belong to
            String rule = matchResult.matchedByRule.get(ai);

            Transactions aTx = allCoreRecords.get(ai);
            Transactions bTx = allThirdPartyRecords.get(bi);
            GlMaintenance coreGl = matchResult.coreGlMap.get(ai);
            GlMaintenance thirdPartyGl = matchResult.thirdPartyGlMap.get(bi);

            buildMatchedTransaction(aTx, coreGl,SourceType.SOURCE, processingDate, rule);
            buildMatchedTransaction(bTx, thirdPartyGl,SourceType.DESTINATION, processingDate, rule);

            transactionsToPersist.add(aTx);
            transactionsToPersist.add(bTx);
            matchedPairs.add(MatchedPair.from(aTx, bTx, rule));

            glStats.get(coreGl.getId()).incrementMatches();
            glStats.get(thirdPartyGl.getId()).incrementMatches();

            if (transactionsToPersist.size() >= BATCH_SIZE) {
                saveBatchTransactions(transactionsToPersist);
                transactionsToPersist.clear();
            }
        }


        for (Transactions exceptionTransaction : unmatchedCore) {
            int index = allCoreRecords.indexOf(exceptionTransaction);
            GlMaintenance gl = coreGlMap.get(index);

            buildExceptionTransaction(exceptionTransaction, gl, SourceType.SOURCE, processingDate);
            transactionsToPersist.add(exceptionTransaction);
            ExceptionRecord coreException = ExceptionRecord.from(exceptionTransaction, SourceType.SOURCE, gl);
            coreExceptions.add(coreException);
            glStats.get(gl.getId()).incrementExceptions();

            if (transactionsToPersist.size() >= BATCH_SIZE) {
                saveBatchTransactions(transactionsToPersist);
                transactionsToPersist.clear();
            }
        }

        for (Transactions exceptionTransaction : unmatchedThirdParty) {
            int index = allThirdPartyRecords.indexOf(exceptionTransaction);
            GlMaintenance gl = thirdPartyGlMap.get(index);

            buildExceptionTransaction(exceptionTransaction, gl, SourceType.DESTINATION, processingDate);
            transactionsToPersist.add(exceptionTransaction);
            ExceptionRecord exceptionRecord = ExceptionRecord.from(exceptionTransaction, SourceType.DESTINATION, gl);
            thirdPartyExceptions.add(exceptionRecord);
            glStats.get(gl.getId()).incrementExceptions();
            if (transactionsToPersist.size() >= BATCH_SIZE) {
                saveBatchTransactions(transactionsToPersist);
                transactionsToPersist.clear();
            }
        }

        if (!transactionsToPersist.isEmpty()) {
            saveBatchTransactions(transactionsToPersist);
        }

        varianceTracking.persistAllVariances(gls, processingDate);
        long persistenceEndTime = System.currentTimeMillis();
        long persistenceTime = persistenceEndTime - persistenceStartTime;
        log.info("Results persisted in {} ms", persistenceTime);
        List<ReconciliationResult> individualGlResults = gls.stream()
                .map(gl -> ReconciliationResult.fromGlStatistics(gl, glStats.get(gl.getId()), processingDateStr))
                .collect(Collectors.toList());

        return ReconciliationResult.moduleSuccess(
                moduleType.getId(),
                processingDateStr,
                executionTs,
                gls.size(),
                allCoreRecords.size(),
                allThirdPartyRecords.size(),
                matchResult.sourceAToB.size(),
                coreExceptions.size() + thirdPartyExceptions.size(),
                matchedPairs,
                coreExceptions,
                thirdPartyExceptions,
                coreDuplicatesIndices,
                thirdPartyDuplicatesIndices,
                individualGlResults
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

    private void buildMatchedTransaction(Transactions original, GlMaintenance gl, SourceType side, Date reconDate, String matchingRule) {
        boolean isOutstanding = original.getReconDate() != null && !original.getReconDate().equals(reconDate) && original.getMatchDate() == null;
        original.setGlMaintenance(gl);
        original.setSource(side);
        original.setStatus("Match");
        if(!isOutstanding) original.setReconDate(reconDate);
        original.setMatchDate(new Date());
        original.setDescription(String.format("Matched via rule: %s | Original RRN: %s", matchingRule, original.getRrn()));
        original.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
    }

    private void buildExceptionTransaction(Transactions original, GlMaintenance gl, SourceType side, Date reconDate) {
        original.setGlMaintenance(gl);
        original.setSource(side);
        original.setReconDate(reconDate);
        if (original.getDescription() == null || original.getDescription().isEmpty()) {
            String reason = original.getExceptionReason() != null ?
                    original.getExceptionReason() : "No match found";
            original.setDescription(String.format("UNMATCHED: %s | Original RRN: %s",
                    reason, original.getRrn()));
        }
        original.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());

    }

    private GlMaintenance validateAndLoadGl(Long glId, ModuleType moduleType) {
        GlMaintenance gl = entityManager.find(GlMaintenance.class, glId);
        if (Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount())) {
            if(gl.getGlNumber() == null || gl.getGlNumber().trim().isEmpty() || gl.getStatementAccountNumber() == null || gl.getStatementAccountNumber().trim().isEmpty()) {
                return null;
            }
        }
        return gl;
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
                case "statementaccount" -> transaction.getStatementAccount();
                case "glaccount" -> transaction.getGlAccount();
                case "customeraccount" -> transaction.getCustomerAccount();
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

    private MatchResult findManyToManyMatches(Map<String, List<Transactions>> coreCombinedMap, Map<String, List<Transactions>> thirdPartyCombinedMap, List<Transactions> sourceA, List<Transactions> sourceB, Map<Integer, GlMaintenance> coreGlMap, Map<Integer, GlMaintenance> thirdPartyGlMap, boolean glNumberMatchWithStatementAccount, Date processingDate, BigDecimal tolerance) {
        MatchResult matchResult = new MatchResult();

        for (String rrn : coreCombinedMap.keySet()) {
            if (thirdPartyCombinedMap.containsKey(rrn)) {
                List<Transactions> coreGroup = coreCombinedMap.get(rrn);
                List<Transactions> thirdPartyGroup = thirdPartyCombinedMap.get(rrn);
                if (groupAmountsMatch(coreGroup, thirdPartyGroup, tolerance)) {
                    markAsMatched(coreGroup, thirdPartyGroup, sourceA, sourceB, coreGlMap, thirdPartyGlMap, matchResult, glNumberMatchWithStatementAccount, processingDate);
                }
            }
        }
        return matchResult;
    }

    private boolean groupAmountsMatch(List<Transactions> coreGroup, List<Transactions> thirdPartyGroup, BigDecimal tolerance) {
        BigDecimal coreTotal = coreGroup
                .stream()
                .filter( t -> t.getTranAmount() != null && t.getTranType() != null)
                .map(t -> {
                    BigDecimal amount1 = t.getTranAmount();
                    String type = t.getTranType().toUpperCase();

                    if (type.contains("C")) {
                        return amount1;
                    } else if (type.contains("D")) {
                        return amount1.negate();
                    } else {
                        return BigDecimal.ZERO;
                    }
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal thirdPartyTotal = thirdPartyGroup
                .stream()
                .filter(t -> t.getTranAmount() != null && t.getTranType() != null)
                .map(t -> {
                    BigDecimal amount2 = t.getTranAmount();
                    String type = t.getTranType().toUpperCase();
                    if (type.contains("C")) {
                        return amount2.negate();
                    } else if (type.contains("D")) {
                        return amount2;
                    } else {
                        return BigDecimal.ZERO;
                    }
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal difference = coreTotal.subtract(thirdPartyTotal).abs();
        return difference.compareTo(tolerance) <= 0;
    }

    private void markAsMatched(List<Transactions> coreGroup, List<Transactions> thirdPartyGroup, List<Transactions> sourceA, List<Transactions> sourceB, Map<Integer, GlMaintenance> coreGlMap, Map<Integer, GlMaintenance> thirdPartyGlMap, MatchResult matchResult, boolean glNumberMatchWithStatementAccount, Date processingDate) {
        //Create Reverse lookups
        Map<Transactions, Integer> coreIndexMap = new IdentityHashMap<>();
        Map<Transactions, Integer> thirdPartyIndexMap = new IdentityHashMap<>();
         for (int i = 0; i < sourceA.size(); i++) coreIndexMap.put(sourceA.get(i), i);
         for (int i = 0; i < sourceB.size(); i++) thirdPartyIndexMap.put(sourceB.get(i), i);

         Set<Integer> matchedB = new HashSet<>(matchResult.sourceAToB.values());

         //Track the available thirdparty txns.
        List<Transactions> availableThirdPartyGroup = new ArrayList<>(thirdPartyGroup);
        Iterator<Transactions> coreIterator = coreGroup.iterator();
        while (coreIterator.hasNext()) {
            Transactions core = coreIterator.next();
            Integer aIndex = coreIndexMap.get(core);
            if (aIndex == null || matchResult.sourceAToB.containsKey(aIndex)) continue;

            Transactions matchedTp = null;
            Integer matchedBi = null;
            Iterator<Transactions> thirdPartyIterator = availableThirdPartyGroup.iterator();
            while (thirdPartyIterator.hasNext()) {
                Transactions thirdParty = thirdPartyIterator.next();
                Integer bIndex = thirdPartyIndexMap.get(thirdParty);
                if (bIndex == null || matchedB.contains(bIndex)) continue;

                GlMaintenance coreGl = coreGlMap.get(aIndex);
                GlMaintenance thirdPartyGl = thirdPartyGlMap.get(bIndex);
                if (glNumberMatchWithStatementAccount && coreGl != null && thirdPartyGl !=null) {
                    ReconHelperMethods.Validator validator = helperMethods.validator(core, thirdParty, coreGl, thirdPartyGl);
                    if (!validator.isValid()) {
                        helperMethods.markUnmatched(core, coreGl, SourceType.SOURCE, processingDate, validator.errorDescription());
                        helperMethods.markUnmatched(thirdParty, thirdPartyGl, SourceType.DESTINATION, processingDate, validator.errorDescription());
                        thirdPartyIterator.remove(); // remove this tp from available
                        matchedTp = null;
                        matchedBi = null;
                        continue;
                    }
                }
                matchedTp = thirdParty;
                matchedBi = bIndex;
                break;
            }

            if (matchedTp != null) {
                GlMaintenance coreGl = coreGlMap.get(aIndex);
                GlMaintenance thirdPartyGl = thirdPartyGlMap.get(matchedBi);
                if (coreGl != null && core.getTranAmount() != null && core.getTranType() != null) {
                    varianceTracking.recordMatchedTxn(coreGl, core.getTranType(), core.getTranAmount());
                }
                if (thirdPartyGl != null && matchedTp.getTranAmount() != null && matchedTp.getTranType() != null) {
                    varianceTracking.recordMatchedTxn(thirdPartyGl, matchedTp.getTranType(), matchedTp.getTranAmount());
                }
                matchResult.sourceAToB.putIfAbsent(aIndex, matchedBi);
                matchResult.matchedByRule.putIfAbsent(aIndex, "MANY_TO_MANY_RRN_MATCH");
                if (coreGl != null) matchResult.coreGlMap.putIfAbsent(aIndex, coreGl);
                if (thirdPartyGl != null) matchResult.thirdPartyGlMap.putIfAbsent(matchedBi, thirdPartyGl);
                matchedB.add(matchedBi);
                availableThirdPartyGroup.remove(matchedTp);
            }
        }

    }

    private MatchResult combineMatchResults(MatchResult matchResult1, MatchResult matchResult2) {
        MatchResult combined = new MatchResult();
        matchResult1.sourceAToB.forEach(combined.sourceAToB::putIfAbsent);
        matchResult1.matchedByRule.forEach(combined.matchedByRule::putIfAbsent);
        matchResult1.coreGlMap.forEach(combined.coreGlMap::putIfAbsent);
        matchResult1.thirdPartyGlMap.forEach(combined.thirdPartyGlMap::putIfAbsent);
        matchResult2.sourceAToB.forEach(combined.sourceAToB::putIfAbsent);
        matchResult2.matchedByRule.forEach(combined.matchedByRule::putIfAbsent);
        matchResult2.coreGlMap.forEach(combined.coreGlMap::putIfAbsent);
        matchResult2.thirdPartyGlMap.forEach(combined.thirdPartyGlMap::putIfAbsent);
        return combined;
    }

    private String normalizeTranType(String tranType, boolean isSourceA, MatchingRuleConfig rule) {
        List<String> sourceTranTypes = rule.getSourceColumnsTranType();
        List<String> destTranTypes = rule.getDestinationColumnsTranType();

        if (sourceTranTypes == null || destTranTypes == null) return tranType;

        boolean sameToDifferent = false;
        for (int i = 0; i < Math.min(sourceTranTypes.size(), destTranTypes.size()); i++) {
            if (!sourceTranTypes.get(i).equalsIgnoreCase(destTranTypes.get(i))) {
                sameToDifferent = true;
                break;
            }
        }

        if (!sameToDifferent || isSourceA) return tranType;

        for (int i = 0; i < destTranTypes.size(); i++) {
            if (tranType.equalsIgnoreCase(destTranTypes.get(i))) {
                return sourceTranTypes.get(i);
            }
        }

        return tranType;
    }

    private void keepVariance(MatchResult matchResult, List<Transactions> allCoreRecords, List<Transactions> allThirdPartyRecords, Map<Integer, GlMaintenance> coreMap, Map<Integer, GlMaintenance> thirdPartyMap) {
        if (matchResult == null || matchResult.sourceAToB == null) return;
        for (Map.Entry<Integer, Integer> entry : matchResult.sourceAToB.entrySet()) {
            int ai = entry.getKey();
            int bi = entry.getValue();
            if (coreMap.get(ai) != null && allCoreRecords.get(ai).getTranAmount() != null) {
                varianceTracking.recordMatchedTxn(coreMap.get(ai), allCoreRecords.get(ai).getTranType(), allCoreRecords.get(ai).getTranAmount());
            }

            if (thirdPartyMap.get(bi) != null && allThirdPartyRecords.get(bi).getTranAmount() != null) {
                varianceTracking.recordMatchedTxn(thirdPartyMap.get(bi), allThirdPartyRecords.get(bi).getTranType(), allThirdPartyRecords.get(bi).getTranAmount());
            }
        }
    }

}