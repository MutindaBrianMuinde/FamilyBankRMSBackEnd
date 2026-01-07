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
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository.MatchingRuleConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service.ReconStatusService;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.TransactionPairIdentifier;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationEngine {

    private final ReconLockRegistry lockRegistry;
    private final ReconHelperMethods helperMethods;
    private final MatchingRuleConfigRepository matchingRuleConfigRepository;
    private final MatchingConfigRepository matchingConfigRepository;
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
                return ReconciliationResult.noGlsUnderModule(moduleTypeId, processingDate);
            }
            log.info("Found {} GLs under this module: {}", gls.size(), gls.stream().map(GlMaintenance::getGlName).collect(Collectors.toList()));

            // Get MatchingConfig which contains both TPIs and MRCs
            Optional<MatchingConfig> matchingConfigOpt = matchingConfigRepository.findById(moduleTypeId);
            if (matchingConfigOpt.isEmpty()) {
                long executionEndTime = System.currentTimeMillis();
                long executionDuration = executionEndTime - executionStartTime;
                for (GlMaintenance gl : gls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, "No matching config configured", gl.getReconType());
                }
                return ReconciliationResult.noRulesConfigured(moduleTypeId, processingDate, executionTs);
            }

            MatchingConfig matchingConfig = matchingConfigOpt.get();

            // Get TransactionPairIdentifiers (for pairing) and MatchingRuleConfigs (for validation)
            List<TransactionPairIdentifier> tpis = matchingConfig.getTransactionPairIdentifiers().stream()
                    .filter(TransactionPairIdentifier::getStatus)
                    .collect(Collectors.toList());

            List<MatchingRuleConfig> rules = matchingConfig.getMatchingRuleConfigs().stream()
                    .filter(MatchingRuleConfig::getStatus)
                    .sorted(Comparator.comparingInt(MatchingRuleConfig::getPriority))
                    .collect(Collectors.toList());

            if (tpis.isEmpty() || rules.isEmpty()) {
                long executionEndTime = System.currentTimeMillis();
                long executionDuration = executionEndTime - executionStartTime;
                for (GlMaintenance gl : gls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, "No rules configured", gl.getReconType());
                }
                return ReconciliationResult.noRulesConfigured(moduleTypeId, processingDate, executionTs);
            }

            log.info("Found {} GLs, {} TPIs and {} MRCs for module", gls.size(), tpis.size(), rules.size());

            validatedGls = new ArrayList<>();
            for (GlMaintenance gl : gls) {
                Optional<ReconMgt> existingRecon = reconMgtRepo.findByGlMaintenanceAndReconDate(gl, processingDate);
                if (existingRecon.isPresent() && Boolean.TRUE.equals(existingRecon.get().getStatus())) {
                    return ReconciliationResult.alreadyReconciled(gl, processingDate, "Reconciliation for GL " + gl.getGlName() + " has already been done for date " + processingDateStr);
                }
                GlMaintenance validatedGl = validateAndLoadGl(gl.getId(), moduleType);
                if (validatedGl == null) {
                    long executionEndTime = System.currentTimeMillis();
                    long executionDuration = executionEndTime - executionStartTime;
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, "GL not eligible", gl.getReconType());
                    return ReconciliationResult.glNotEligible(gl.getId(), processingDate);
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
                return ReconciliationResult.noDataFound(moduleTypeId, processingDate);
            }

            log.info("Total data - Core: {}, ThirdParty: {}", allCoreRecords.size(), allThirdPartyRecords.size());

            try {
                ReconciliationResult result = reconcile(moduleType, gls, allCoreRecords, allThirdPartyRecords,
                        coreGlMap, thirdPartyGlMap, tpis, rules, processingDate, processingDateStr, executionTs);
                reconciliationSuccess = true;
                return result;
            } catch (Exception e) {
                reconciliationSuccess = false;
                audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.FAILED,
                        Map.of("Initiating reconciliation date " + processingDateStr + " For Module", moduleType.getModuleName()),
                        "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());
                return ReconciliationResult.glReconciliationFailed(validatedGls.get(0), processingDate, "Engine failed... ");
            }

        } finally {
            long executionEndTime = System.currentTimeMillis();
            long executionDuration = executionEndTime - executionStartTime;
            if (processingDate != null && validatedGls != null && !validatedGls.isEmpty()) {
                for (GlMaintenance gl: validatedGls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, reconciliationSuccess,
                            reconciliationSuccess ? "Success" : "Failed", gl.getReconType());
                }
            }
            varianceTracking.cleanUp();
            lockRegistry.release(lockKey);
        }
    }

    private ReconciliationResult reconcile(ModuleType moduleType,
                                           List<GlMaintenance> gls,
                                           List<Transactions> allCoreRecords,
                                           List<Transactions> allThirdPartyRecords,
                                           Map<Integer, GlMaintenance> coreGlMap,
                                           Map<Integer, GlMaintenance> thirdPartyGlMap,
                                           List<TransactionPairIdentifier> tpis,
                                           List<MatchingRuleConfig> rules,
                                           Date processingDate,
                                           String processingDateStr,
                                           String executionTs) {

        for (GlMaintenance gl : gls) {
            varianceTracking.trackPerGl(gl);
        }

        boolean hasManyToManyMatching = Boolean.TRUE.equals(moduleType.getHasManyToManyMatching());
        boolean glNumberMatchWithStatementAccount = Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount());

        // Identify and separate duplicates using TPIs
        Map<String, Transactions> uniqueCoreTxns = new HashMap<>();
        Map<String, Transactions> uniqueThirdPartyTxns = new HashMap<>();
        List<Transactions> coreDuplicates = new ArrayList<>();
        List<Transactions> thirdPartyDuplicates = new ArrayList<>();

        identifyAndSeparateDuplicates(allCoreRecords, tpis, uniqueCoreTxns, coreDuplicates, true);
        identifyAndSeparateDuplicates(allThirdPartyRecords, tpis, uniqueThirdPartyTxns, thirdPartyDuplicates, false);

        log.info("Unique Core: {}, Unique ThirdParty: {}", uniqueCoreTxns.size(), uniqueThirdPartyTxns.size());
        log.info("Core Duplicates: {}, ThirdParty Duplicates: {}", coreDuplicates.size(), thirdPartyDuplicates.size());

        MatchResult matchResult;
        if (hasManyToManyMatching) {
            matchResult = processManyToMany(allCoreRecords, allThirdPartyRecords, tpis, rules,
                    coreGlMap, thirdPartyGlMap, coreDuplicates, thirdPartyDuplicates,
                    glNumberMatchWithStatementAccount, processingDate);
        } else {
            matchResult = matchRecordsOneToOne(uniqueCoreTxns, uniqueThirdPartyTxns, allCoreRecords,
                    allThirdPartyRecords, tpis, rules, coreGlMap, thirdPartyGlMap,
                    glNumberMatchWithStatementAccount, processingDate);
        }

        keepVariance(matchResult, allCoreRecords, allThirdPartyRecords, coreGlMap, thirdPartyGlMap);

        audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.SUCCESS,
                Map.of("Initiating reconciliation date " + processingDateStr + " For Module", moduleType.getModuleName()),
                "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());

        return persistResults(moduleType, gls, allCoreRecords, allThirdPartyRecords,
                coreGlMap, thirdPartyGlMap, matchResult, processingDate, processingDateStr, executionTs);
    }

    private void identifyAndSeparateDuplicates(List<Transactions> records,
                                               List<TransactionPairIdentifier> tpis,
                                               Map<String, Transactions> uniqueTxns,
                                               List<Transactions> duplicates,
                                               boolean isCore) {

        if (tpis.isEmpty()) return;

        // Use the first TPI for duplicate detection (typically RRN or Transaction ID)
        TransactionPairIdentifier tpi = tpis.get(0);
        String column = isCore ? tpi.getSourceColumn() : tpi.getDestinationColumn();

        Map<String, Transactions> seen = new HashMap<>();

        for (Transactions tx : records) {
            Object value = getFieldValue(tx, column);
            if (value == null) continue;

            String key = value.toString().toUpperCase().trim();

            if (seen.containsKey(key)) {
                // Found a duplicate
                Transactions firstOccurrence = seen.get(key);
                if (!duplicates.contains(firstOccurrence)) {
                    duplicates.add(firstOccurrence);
                }
                duplicates.add(tx);

                // Remove from unique map if it was added earlier
                uniqueTxns.remove(tx.getRrn());
            } else {
                seen.put(key, tx);
                uniqueTxns.put(tx.getRrn(), tx);
            }
        }
    }

    private MatchResult processManyToMany(List<Transactions> sourceA,
                                          List<Transactions> sourceB,
                                          List<TransactionPairIdentifier> tpis,
                                          List<MatchingRuleConfig> rules,
                                          Map<Integer, GlMaintenance> coreGlMap,
                                          Map<Integer, GlMaintenance> thirdPartyGlMap,
                                          List<Transactions> coreDuplicates,
                                          List<Transactions> thirdPartyDuplicates,
                                          boolean glNumberMatchWithStatementAccount,
                                          Date processingDate) {

        // First, do one-to-one matching on non-duplicates
        Map<String, Transactions> uniqueCoreTxns = new HashMap<>();
        Map<String, Transactions> uniqueThirdPartyTxns = new HashMap<>();

        // Build unique maps excluding duplicates
        for (Transactions tx : sourceA) {
            if (!coreDuplicates.contains(tx)) {
                uniqueCoreTxns.put(tx.getRrn(), tx);
            }
        }
        for (Transactions tx : sourceB) {
            if (!thirdPartyDuplicates.contains(tx)) {
                uniqueThirdPartyTxns.put(tx.getRrn(), tx);
            }
        }

        MatchResult oneToOneResult = matchRecordsOneToOne(uniqueCoreTxns, uniqueThirdPartyTxns,
                sourceA, sourceB, tpis, rules, coreGlMap, thirdPartyGlMap,
                glNumberMatchWithStatementAccount, processingDate);

        // Then handle many-to-many for duplicates and unmatched transactions
        Set<Integer> matchedAIndices = new HashSet<>(oneToOneResult.sourceAToB.keySet());
        Set<Integer> matchedBIndices = new HashSet<>(oneToOneResult.sourceAToB.values());

        Map<String, List<Transactions>> coreCombinedMap = buildRrnMap(sourceA, matchedAIndices, coreDuplicates);
        Map<String, List<Transactions>> thirdPartyCombinedMap = buildRrnMap(sourceB, matchedBIndices, thirdPartyDuplicates);

        BigDecimal tolerance = BigDecimal.ZERO;
        if (!rules.isEmpty()) {
            MatchingRuleConfig ruleConfig = rules.get(0);
            tolerance = ruleConfig.getTolerance() != null ? ruleConfig.getTolerance() :
                    (coreGlMap.isEmpty() ? BigDecimal.ZERO : coreGlMap.values().iterator().next().getTolerance());
        }

        MatchResult manyToManyResult = findManyToManyMatches(coreCombinedMap, thirdPartyCombinedMap,
                sourceA, sourceB, coreGlMap, thirdPartyGlMap, glNumberMatchWithStatementAccount,
                processingDate, tolerance);

        return combineMatchResults(oneToOneResult, manyToManyResult);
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

    private MatchResult matchRecordsOneToOne(Map<String, Transactions> uniqueCoreTxns,
                                             Map<String, Transactions> uniqueThirdPartyTxns,
                                             List<Transactions> allCoreRecords,
                                             List<Transactions> allThirdPartyRecords,
                                             List<TransactionPairIdentifier> tpis,
                                             List<MatchingRuleConfig> rules,
                                             Map<Integer, GlMaintenance> coreGlMap,
                                             Map<Integer, GlMaintenance> thirdPartyGlMap,
                                             boolean glNumberMatchWithStatementAccount,
                                             Date processingDate) {

        MatchResult result = new MatchResult();

        for (Map.Entry<String, Transactions> entry : uniqueCoreTxns.entrySet()) {
            Transactions coreTxn = entry.getValue();
            int ai = allCoreRecords.indexOf(coreTxn);
            if (ai == -1) continue;

            // Find potential pair using TransactionPairIdentifiers
            Optional<Transactions> matchedThirdParty = findPairer(coreTxn, uniqueThirdPartyTxns, tpis);

            if (matchedThirdParty.isPresent()) {
                Transactions thirdPartyTxn = matchedThirdParty.get();
                int bi = allThirdPartyRecords.indexOf(thirdPartyTxn);
                if (bi == -1) continue;

                // Validate with all MatchingRuleConfigs
                boolean allRulesPass = applyAllRules(coreTxn, thirdPartyTxn, rules);

                if (!allRulesPass) {
                    markAsException(coreTxn, coreGlMap.get(ai), SourceType.SOURCE, processingDate,
                            "One or more validation rules failed");
                    continue;
                }

                // Check tolerance for amount columns
                GlMaintenance coreGl = coreGlMap.get(ai);
                if (!checkAllTolerances(coreTxn, thirdPartyTxn, rules, coreGl)) {
                    markAsException(coreTxn, coreGl, SourceType.SOURCE, processingDate,
                            "Amount tolerance exceeded");
                    continue;
                }

                // Check GL validation if needed
                GlMaintenance thirdPartyGl = thirdPartyGlMap.get(bi);
                if (glNumberMatchWithStatementAccount) {
                    ReconHelperMethods.Validator validator =
                            helperMethods.validator(coreTxn, thirdPartyTxn, coreGl, thirdPartyGl);
                    if (!validator.isValid()) {
                        markAsException(coreTxn, coreGl, SourceType.SOURCE, processingDate,
                                "WRONG_ACCOUNT: " + validator.errorDescription());
                        markAsException(thirdPartyTxn, thirdPartyGl, SourceType.DESTINATION,
                                processingDate, "WRONG_ACCOUNT: " + validator.errorDescription());
                        continue;
                    }
                }

                // Record successful match
                result.sourceAToB.put(ai, bi);
                result.matchedByRule.put(ai, getMatchingRuleName(tpis, coreTxn, thirdPartyTxn));
                result.coreGlMap.put(ai, coreGl);
                result.thirdPartyGlMap.put(bi, thirdPartyGl);

                uniqueThirdPartyTxns.remove(thirdPartyTxn.getRrn());
                trackVarianceForMatch(coreTxn, thirdPartyTxn, coreGl, thirdPartyGl);

            } else {
                // No pair found
                markAsException(coreTxn, coreGlMap.get(ai), SourceType.SOURCE, processingDate,
                        "No matching transaction found");
            }
        }

        return result;
    }

    private Optional<Transactions> findPairer(Transactions coreTxn,
                                              Map<String, Transactions> uniqueThirdPartyTransactions,
                                              List<TransactionPairIdentifier> transactionPairIdentifiers) {

        for (TransactionPairIdentifier tpi : transactionPairIdentifiers) {
            Optional<Transactions> matchedThirdParty = uniqueThirdPartyTransactions.values().stream()
                    .filter(thirdPartyTxn -> {
                        Object coreValue = getFieldValue(coreTxn, tpi.getSourceColumn());
                        Object thirdPartyValue = getFieldValue(thirdPartyTxn, tpi.getDestinationColumn());
                        return applyOperator(tpi.getOperator(), coreValue, thirdPartyValue,
                                tpi.getValue(), tpi.getGroup());
                    })
                    .findFirst();

            if (matchedThirdParty.isPresent()) {
                return matchedThirdParty;
            }
        }
        return Optional.empty();
    }

    private boolean applyAllRules(Transactions coreTxn, Transactions thirdPartyTxn,
                                  List<MatchingRuleConfig> rules) {

        for (MatchingRuleConfig rule : rules) {
            Object coreValue = getFieldValue(coreTxn, rule.getSourceColumn());
            Object thirdPartyValue = getFieldValue(thirdPartyTxn, rule.getDestinationColumn());

            boolean rulePasses = applyOperator(rule.getOperator(), coreValue, thirdPartyValue,
                    rule.getValue(), rule.getGroup());

            if (!rulePasses) {
                return false;
            }
        }
        return true;
    }

    private boolean checkAllTolerances(Transactions coreTxn, Transactions thirdPartyTxn,
                                       List<MatchingRuleConfig> rules, GlMaintenance coreGl) {

        for (MatchingRuleConfig rule : rules) {
            // Only check tolerance for amount columns
            if (!helperMethods.isAmountColumn(rule.getSourceColumn())) {
                continue;
            }

            BigDecimal tolerance = rule.getTolerance() != null ?
                    rule.getTolerance() :
                    (coreGl != null ? coreGl.getTolerance() : BigDecimal.ZERO);

            BigDecimal amount1 = helperMethods.safeBigDecimal(getFieldValue(coreTxn, rule.getSourceColumn()));
            BigDecimal amount2 = helperMethods.safeBigDecimal(getFieldValue(thirdPartyTxn, rule.getDestinationColumn()));

            if (amount1 == null || amount2 == null) {
                return false;
            }

            BigDecimal difference = amount1.subtract(amount2).abs();
            if (difference.compareTo(tolerance) > 0) {
                return false;
            }
        }

        return true;
    }

    private boolean applyOperator(Operator operator, Object sourceColumnValue,
                                  Object destinationColumnValue, String value, Integer group) {

        String src = sourceColumnValue != null ? sourceColumnValue.toString() : null;
        String dst = destinationColumnValue != null ? destinationColumnValue.toString() : null;

        return switch (operator) {
            case EQUALS -> Objects.equals(src, dst);
            case NOT_EQUALS -> !Objects.equals(src, dst);
            case CONTAINS -> containsLogic(src, dst, value, group);
            case NOT_CONTAINS -> !containsLogic(src, dst, value, group);
            case EMPTY -> (src == null || src.isBlank()) && (dst == null || dst.isBlank());
            case NOT_EMPTY -> src != null && !src.isBlank() && dst != null && !dst.isBlank();
            case MATCH_REGEX -> regexGroupEquals(src, dst, value, group);
            case NOT_MATCH_REGEX -> !regexGroupEquals(src, dst, value, group);
            default -> throw new IllegalArgumentException("Unsupported operator: " + operator);
        };
    }

    private boolean containsLogic(String src, String dst, String regex, Integer group) {
        if (src == null || dst == null) {
            return false;
        }

        if (regex == null || regex.isBlank()) {
            return src.contains(dst) || dst.contains(src);
        }

        return regexGroupEquals(src, dst, regex, group);
    }

    private boolean regexGroupEquals(String src, String dst, String regex, Integer group) {
        if (src == null || dst == null || regex == null || group == null) {
            return false;
        }

        Pattern pattern = Pattern.compile(regex);

        Matcher srcMatcher = pattern.matcher(src);
        Matcher dstMatcher = pattern.matcher(dst);

        if (!srcMatcher.find() || !dstMatcher.find()) {
            return false;
        }

        if (group > srcMatcher.groupCount() || group > dstMatcher.groupCount()) {
            return false;
        }

        String srcGroup = srcMatcher.group(group);
        String dstGroup = dstMatcher.group(group);

        return Objects.equals(srcGroup, dstGroup);
    }

    private void markAsException(Transactions transaction, GlMaintenance gl,
                                 SourceType sourceType, Date processingDate,
                                 String reason) {
        transaction.setStatus("Exception");
        transaction.setExceptionReason(getExceptionCategory(reason));
        transaction.setDescription(reason);
        transaction.setGlMaintenance(gl);
        transaction.setSource(sourceType);
        transaction.setReconDate(processingDate);
        transaction.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
    }

    private String getExceptionCategory(String reason) {
        if (reason.contains("WRONG_ACCOUNT")) return "Wrong Account Completion";
        if (reason.contains("tolerance") || reason.contains("Amount")) return "Amount Mismatch";
        if (reason.contains("validation") || reason.contains("rules")) return "Validation Failed";
        if (reason.contains("No matching")) return "Unmatched Transaction";
        return "Unmatched";
    }

    private String getMatchingRuleName(List<TransactionPairIdentifier> tpis,
                                       Transactions coreTxn, Transactions thirdPartyTxn) {
        // Return the TPI that successfully paired them
        for (TransactionPairIdentifier tpi : tpis) {
            Object coreValue = getFieldValue(coreTxn, tpi.getSourceColumn());
            Object thirdPartyValue = getFieldValue(thirdPartyTxn, tpi.getDestinationColumn());

            if (applyOperator(tpi.getOperator(), coreValue, thirdPartyValue,
                    tpi.getValue(), tpi.getGroup())) {
                return tpi.getSourceColumn() != null ? tpi.getDestinationColumn() : "MANUAL_MATCH";
            }
        }
        return "MANUAL_MATCH";
    }

    private void trackVarianceForMatch(Transactions coreTxn, Transactions thirdPartyTxn,
                                       GlMaintenance coreGl, GlMaintenance thirdPartyGl) {

        if (coreGl != null && coreTxn.getTranAmount() != null && coreTxn.getTranType() != null) {
            varianceTracking.recordMatchedTxn(coreGl, coreTxn.getTranType(), coreTxn.getTranAmount());
        }
        if (thirdPartyGl != null && thirdPartyTxn.getTranAmount() != null && thirdPartyTxn.getTranType() != null) {
            varianceTracking.recordMatchedTxn(thirdPartyGl, thirdPartyTxn.getTranType(), thirdPartyTxn.getTranAmount());
        }
    }

    private Map<String, List<Transactions>> buildRrnMap(List<Transactions> records,
                                                        Set<Integer> matchedIndices,
                                                        List<Transactions> duplicateTransactions) {

        Map<String, List<Transactions>> rrnMap = new HashMap<>();

        for (int i = 0; i < records.size(); i++) {
            boolean isUnmatched = !matchedIndices.contains(i);
            boolean isDuplicate = duplicateTransactions.contains(records.get(i));

            if ((isUnmatched || isDuplicate) && records.get(i).getRrn() != null) {
                String rrn = records.get(i).getRrn().trim();
                rrnMap.computeIfAbsent(rrn, k -> new ArrayList<>()).add(records.get(i));
            }
        }

        return rrnMap;
    }

    private MatchResult findManyToManyMatches(Map<String, List<Transactions>> coreCombinedMap,
                                              Map<String, List<Transactions>> thirdPartyCombinedMap,
                                              List<Transactions> sourceA,
                                              List<Transactions> sourceB,
                                              Map<Integer, GlMaintenance> coreGlMap,
                                              Map<Integer, GlMaintenance> thirdPartyGlMap,
                                              boolean glNumberMatchWithStatementAccount,
                                              Date processingDate,
                                              BigDecimal tolerance) {

        MatchResult matchResult = new MatchResult();

        for (String rrn : coreCombinedMap.keySet()) {
            if (thirdPartyCombinedMap.containsKey(rrn)) {
                List<Transactions> coreGroup = coreCombinedMap.get(rrn);
                List<Transactions> thirdPartyGroup = thirdPartyCombinedMap.get(rrn);

                if (groupAmountsMatch(coreGroup, thirdPartyGroup, tolerance)) {
                    markManyToManyAsMatched(coreGroup, thirdPartyGroup, sourceA, sourceB,
                            coreGlMap, thirdPartyGlMap, matchResult, glNumberMatchWithStatementAccount,
                            processingDate);
                }
            }
        }
        return matchResult;
    }

    private boolean groupAmountsMatch(List<Transactions> coreGroup,
                                      List<Transactions> thirdPartyGroup,
                                      BigDecimal tolerance) {

        BigDecimal coreTotal = coreGroup.stream()
                .filter(t -> t.getTranAmount() != null && t.getTranType() != null)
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

        BigDecimal thirdPartyTotal = thirdPartyGroup.stream()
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

    private void markManyToManyAsMatched(List<Transactions> coreGroup,
                                         List<Transactions> thirdPartyGroup,
                                         List<Transactions> sourceA,
                                         List<Transactions> sourceB,
                                         Map<Integer, GlMaintenance> coreGlMap,
                                         Map<Integer, GlMaintenance> thirdPartyGlMap,
                                         MatchResult matchResult,
                                         boolean glNumberMatchWithStatementAccount,
                                         Date processingDate) {

        // Create reverse lookups
        Map<Transactions, Integer> coreIndexMap = new HashMap<>();
        Map<Transactions, Integer> thirdPartyIndexMap = new HashMap<>();

        for (int i = 0; i < sourceA.size(); i++) coreIndexMap.put(sourceA.get(i), i);
        for (int i = 0; i < sourceB.size(); i++) thirdPartyIndexMap.put(sourceB.get(i), i);

        Set<Integer> matchedB = new HashSet<>(matchResult.sourceAToB.values());

        // Track available third party transactions
        List<Transactions> availableThirdPartyGroup = new ArrayList<>(thirdPartyGroup);

        for (Transactions core : coreGroup) {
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

                if (glNumberMatchWithStatementAccount && coreGl != null && thirdPartyGl != null) {
                    ReconHelperMethods.Validator validator = helperMethods.validator(core, thirdParty, coreGl, thirdPartyGl);
                    if (!validator.isValid()) {
                        helperMethods.markUnmatched(core, coreGl, SourceType.SOURCE, processingDate, validator.errorDescription());
                        helperMethods.markUnmatched(thirdParty, thirdPartyGl, SourceType.DESTINATION, processingDate, validator.errorDescription());
                        thirdPartyIterator.remove();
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
            String executionTs) {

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
            if (!matchResult.sourceAToB.containsKey(i)) {
                unmatchedCore.add(allCoreRecords.get(i));
            }
        }

        for (int i = 0; i < allThirdPartyRecords.size(); i++) {
            if (!matchedBIndices.contains(i)) {
                unmatchedThirdParty.add(allThirdPartyRecords.get(i));
            }
        }

        if (!unmatchedCore.isEmpty() || !unmatchedThirdParty.isEmpty()) {
            reconStatusService.classifyRecords(unmatchedCore, unmatchedThirdParty, moduleType.getId());
        }

        int BATCH_SIZE = 10000;
        for (Map.Entry<Integer, Integer> entry : matchResult.sourceAToB.entrySet()) {
            int ai = entry.getKey();
            int bi = entry.getValue();
            String rule = matchResult.matchedByRule.get(ai);

            Transactions aTx = allCoreRecords.get(ai);
            Transactions bTx = allThirdPartyRecords.get(bi);
            GlMaintenance coreGl = matchResult.coreGlMap.get(ai);
            GlMaintenance thirdPartyGl = matchResult.thirdPartyGlMap.get(bi);

            buildMatchedTransaction(aTx, coreGl, SourceType.SOURCE, processingDate, rule);
            buildMatchedTransaction(bTx, thirdPartyGl, SourceType.DESTINATION, processingDate, rule);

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
                .map(gl -> ReconciliationResult.fromGlStatistics(gl, glStats.get(gl.getId()), processingDate))
                .collect(Collectors.toList());

        return ReconciliationResult.moduleSuccess(
                moduleType.getId(),
                processingDate,
                executionTs,
                gls.size(),
                allCoreRecords.size(),
                allThirdPartyRecords.size(),
                matchResult.sourceAToB.size(),
                coreExceptions.size() + thirdPartyExceptions.size(),
                matchedPairs,
                coreExceptions,
                thirdPartyExceptions,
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
        if (!isOutstanding) original.setReconDate(reconDate);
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
            if (gl.getGlNumber() == null || gl.getGlNumber().trim().isEmpty() ||
                    gl.getStatementAccountNumber() == null || gl.getStatementAccountNumber().trim().isEmpty()) {
                return null;
            }
        }
        return gl;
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
        } catch (Exception e) {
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

    private void keepVariance(MatchResult matchResult, List<Transactions> allCoreRecords,
                              List<Transactions> allThirdPartyRecords,
                              Map<Integer, GlMaintenance> coreMap,
                              Map<Integer, GlMaintenance> thirdPartyMap) {

        if (matchResult == null || matchResult.sourceAToB == null) return;

        for (Map.Entry<Integer, Integer> entry : matchResult.sourceAToB.entrySet()) {
            int ai = entry.getKey();
            int bi = entry.getValue();

            if (coreMap.get(ai) != null && allCoreRecords.get(ai).getTranAmount() != null) {
                varianceTracking.recordMatchedTxn(coreMap.get(ai),
                        allCoreRecords.get(ai).getTranType(), allCoreRecords.get(ai).getTranAmount());
            }

            if (thirdPartyMap.get(bi) != null && allThirdPartyRecords.get(bi).getTranAmount() != null) {
                varianceTracking.recordMatchedTxn(thirdPartyMap.get(bi),
                        allThirdPartyRecords.get(bi).getTranType(), allThirdPartyRecords.get(bi).getTranAmount());
            }
        }
    }
}