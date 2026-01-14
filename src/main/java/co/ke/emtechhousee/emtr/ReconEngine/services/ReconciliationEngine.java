package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.*;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service.ReconStatusService;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.Utils.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtService;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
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
        Date reconDate = helperMethods.parseProcessingDate(processingDateStr);
        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId, reconDate);
        if (!lockRegistry.tryAcquire(lockKey)) {
            throw new IllegalStateException("Reconciliation already running for Module " + moduleTypeId + " and date " + reconDate);
        }

        List<GlMaintenance> validatedGls = null;
        Date processingDate = null;
        boolean reconciliationSuccess = false;

        try {
            log.info("Reconciliation started for module={}, date={}", moduleTypeId, reconDate);
            processingDate = helperMethods.parseProcessingDate(processingDateStr);

            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
            if (gls.isEmpty()) {
                throw new ResourceNotFoundException("No active gls configured under this module");
            }
            log.info("Found {} GLs under this module: {}", gls.size(), gls.stream().map(GlMaintenance::getGlName).collect(Collectors.toList()));


            Optional<MatchingConfig> matchingConfigOpt = matchingConfigRepository.findById(moduleTypeId);
            if (matchingConfigOpt.isEmpty()) {
                long executionEndTime = System.currentTimeMillis();
                long executionDuration = executionEndTime - executionStartTime;
                for (GlMaintenance gl : gls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, "No matching config configured");
                }
                throw new ResourceNotFoundException("No matching configurations associated to this module");
            }

            MatchingConfig matchingConfig = matchingConfigOpt.get();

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
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, "No rules configured");
                }
                throw new ResourceNotFoundException("No TPIs or MRCs associated to specified matching config");
            }

            log.info("Found {} GLs, {} TPIs and {} MRCs for module", gls.size(), tpis.size(), rules.size());

            validatedGls = new ArrayList<>();
            for (GlMaintenance gl : gls) {
                Optional<ReconMgt> existingRecon = reconMgtRepo.findByGlMaintenanceAndReconDate(gl, processingDate);
                if (existingRecon.isPresent() && Boolean.TRUE.equals(existingRecon.get().getStatus())) {
                    throw new ResourceValidationException("Reconciliation for GL " + gl.getGlName() + " has already been done for date " + processingDate);
                }
                GlMaintenance validatedGl = validateAndLoadGl(gl.getId(), moduleType);
                if (validatedGl == null) {
                    long executionEndTime = System.currentTimeMillis();
                    long executionDuration = executionEndTime - executionStartTime;
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, "GL not eligible");
                    throw new ResourceValidationException("One or more gls are not eligible for RECON");
                }
                validatedGls.add(validatedGl);
            }

            List<Transactions> allCoreRecords = new ArrayList<>();
            List<Transactions> allThirdPartyRecords = new ArrayList<>();
            Map<Integer, GlMaintenance> coreGlMap = new HashMap<>();
            Map<Integer, GlMaintenance> thirdPartyGlMap = new HashMap<>();

            boolean isCoreCombined = Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles());
            boolean isThirdPartyCombined = Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles());

            helperMethods.getRecords(validatedGls, processingDateStr, processingDate, allCoreRecords, allThirdPartyRecords, coreGlMap, thirdPartyGlMap, isCoreCombined, isThirdPartyCombined, moduleTypeId);

//            log.info("=== First 5 CORE records");
//            int coreLimit = Math.min(5, allCoreRecords.size());
//            for (int i = 0; i < coreLimit; i++) {
//                Transactions txn = allCoreRecords.get(i);
//                log.info("Core[{}]: rrn={}, amount={}, type={}, date={}, gl={}",
//                        i,
//                        txn.getRrn(),
//                        txn.getTranAmount(),
//                        txn.getTranType(),
//                        txn.getTranDate(),
//                        txn.getGlMaintenance() != null ? txn.getGlMaintenance().getGlName() : "?"
//                );
//            }
//
//            log.info("First 5 THIRD-PARTY records");
//            int tpLimit = Math.min(5, allThirdPartyRecords.size());
//            for (int i = 0; i < tpLimit; i++) {
//                Transactions txn = allThirdPartyRecords.get(i);
//                log.info("ThirdParty[{}]: rrn={}, amount={}, type={}, date={}, gl={}",
//                        i,
//                        txn.getRrn(),
//                        txn.getTranAmount(),
//                        txn.getTranType(),
//                        txn.getTranDate(),
//                        txn.getGlMaintenance() != null ? txn.getGlMaintenance().getGlName() : "?"
//                );
//            }

            log.info(".........................................................................");

            ////Separate unique and duplicate transactions during map population
            Map<String, Transactions> uniqueCoreTransactions = new HashMap<>();
            Map<String, Transactions> uniqueThirdPartyTransactions = new HashMap<>();
            List<Transactions> coreDuplicates = new ArrayList<>();
            List<Transactions> thirdPartyDuplicates = new ArrayList<>();

            Map<String, List<Transactions>> coreTpiGroupMap = new HashMap<>();
            for (int i = 0; i < allCoreRecords.size(); i++) {
                Transactions txn = allCoreRecords.get(i);
                GlMaintenance gl = coreGlMap.get(i);
                txn.setGlMaintenance(gl);

                if (txn.getRrn() != null) {
                    for (TransactionPairIdentifier tpi : tpis) {
                        Object val = getFieldValue(txn, tpi.getSourceColumn());
                        if (val != null) {
                            String key = tpi.getId() + "::" + val.toString().trim().toUpperCase();
                            coreTpiGroupMap.computeIfAbsent(key, k -> new ArrayList<>()).add(txn);
                        }
                    }
                }
            }

            Set<Transactions> coreDuplicateSet = new HashSet<>();
            coreTpiGroupMap.values().stream().filter(list -> list.size() > 1).forEach(coreDuplicateSet::addAll);

            for (Transactions txn : allCoreRecords) {
                if (coreDuplicateSet.contains(txn)) {
                    coreDuplicates.add(txn);
                } else if (txn.getRrn() != null) {
                    uniqueCoreTransactions.put(txn.getRrn(), txn);
                }
            }

            Map<String, List<Transactions>> thirdPartyTpiGroupMap = new HashMap<>();
            for (int i = 0; i < allThirdPartyRecords.size(); i++) {
                Transactions txn = allThirdPartyRecords.get(i);
                GlMaintenance gl = thirdPartyGlMap.get(i);
                txn.setGlMaintenance(gl);

                if (txn.getRrn() != null) {
                    // Build TPI keys for this transaction
                    for (TransactionPairIdentifier tpi : tpis) {
                        Object val = getFieldValue(txn, tpi.getDestinationColumn());
                        if (val != null) {
                            String key = tpi.getId() + "::" + val.toString().trim().toUpperCase();
                            thirdPartyTpiGroupMap.computeIfAbsent(key, k -> new ArrayList<>()).add(txn);
                        }
                    }
                }
            }

            Set<Transactions> thirdPartyDuplicateSet = new HashSet<>();
            thirdPartyTpiGroupMap.values().stream()
                    .filter(list -> list.size() > 1)
                    .forEach(thirdPartyDuplicateSet::addAll);

            for (Transactions txn : allThirdPartyRecords) {
                if (thirdPartyDuplicateSet.contains(txn)) {
                    thirdPartyDuplicates.add(txn);
                } else if (txn.getRrn() != null) {
                    uniqueThirdPartyTransactions.put(txn.getRrn(), txn);
                }
            }

            log.info("Total data - Core: {}, ThirdParty: {}", allCoreRecords.size(), allThirdPartyRecords.size());
            log.info(".........................................................................................................................................................");
            log.info("Total data - Unique Core: {}, Unique ThirdParty: {}", uniqueCoreTransactions.size(), uniqueThirdPartyTransactions.size());
            log.info("Core Duplicates: {}, ThirdParty Duplicates: {}", coreDuplicates.size(), thirdPartyDuplicates.size());

            if (uniqueCoreTransactions.isEmpty() && uniqueThirdPartyTransactions.isEmpty() &&
                    coreDuplicates.isEmpty() && thirdPartyDuplicates.isEmpty()) {
                reconciliationSuccess = true;
                long executionEndTime = System.currentTimeMillis();
                long executionDuration = executionEndTime - executionStartTime;
                for (GlMaintenance gl : validatedGls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, true, "No data found");
                }
                throw new ResourceNotFoundException("No data found for Reconciliation");
            }



            try {
                ReconciliationResult result = reconcile(moduleType, gls, uniqueCoreTransactions, uniqueThirdPartyTransactions,
                        coreDuplicates, thirdPartyDuplicates, tpis, rules, processingDate);
                reconciliationSuccess = true;
                return result;
            } catch (Exception e) {
                reconciliationSuccess = false;
                audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.FAILED,
                        Map.of("Initiating reconciliation date " + processingDate + " For Module", moduleType.getModuleName()),
                        "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());
                throw new RuntimeException("The engine has failed, please contact your system admin for assistance");
            }

        } finally {
            long executionEndTime = System.currentTimeMillis();
            long executionDuration = executionEndTime - executionStartTime;
            if (processingDate != null && validatedGls != null && !validatedGls.isEmpty()) {
                for (GlMaintenance gl: validatedGls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, reconciliationSuccess,
                            reconciliationSuccess ? "Success" : "Failed");
                }
            }
            varianceTracking.cleanUp();
            lockRegistry.release(lockKey);
        }
    }


    private ReconciliationResult reconcile(ModuleType moduleType, List<GlMaintenance> gls,
                                           Map<String, Transactions> uniqueCoreTransactions,
                                           Map<String, Transactions> uniqueThirdPartyTransactions,
                                           List<Transactions> coreDuplicates,
                                           List<Transactions> thirdPartyDuplicates,
                                           List<TransactionPairIdentifier> tpis,
                                           List<MatchingRuleConfig> rules,
                                           Date processingDate) {

        for (GlMaintenance gl : gls) {
            varianceTracking.trackPerGl(gl);
        }

        boolean hasManyToManyMatching = Boolean.TRUE.equals(moduleType.getHasManyToManyMatching());
        boolean glNumberMatchWithStatementAccount = Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount());

        MatchResult matchResult;
        List<Transactions> unmatchedCore = new ArrayList<>();
        List<Transactions> unmatchedThirdParty = new ArrayList<>();
        if (hasManyToManyMatching) {
            Map<String, Transactions> allCoreTransactions = new HashMap<>(uniqueCoreTransactions);
            coreDuplicates.forEach(txn -> {
                if (txn.getRrn() != null) {
                    allCoreTransactions.put(txn.getRrn(), txn);
                }
            });

            Map<String, Transactions> allThirdPartyTransactions = new HashMap<>(uniqueThirdPartyTransactions);
            thirdPartyDuplicates.forEach(txn -> {
                if (txn.getRrn() != null) {
                    allThirdPartyTransactions.put(txn.getRrn(), txn);
                }
            });

            matchResult = processManyToMany(allCoreTransactions, allThirdPartyTransactions, tpis, rules,
                    coreDuplicates, thirdPartyDuplicates, glNumberMatchWithStatementAccount, processingDate);
            Set<String> matchedCoreRrns = matchResult.coreToThirdParty.keySet();
            Set<String> matchedThirdPartyRrns = new HashSet<>(matchResult.coreToThirdParty.values());
            for(Map.Entry<String, Transactions> entry : allCoreTransactions.entrySet()) {
                if (!matchedCoreRrns.contains(entry.getKey())) {
                    unmatchedCore.add(entry.getValue());
                }
            }

            for (Map.Entry<String, Transactions> entry : allThirdPartyTransactions.entrySet()) {
                if (!matchedThirdPartyRrns.contains(entry.getKey())) {
                    unmatchedThirdParty.add(entry.getValue());
                }
            }


        } else {
            matchResult = matchRecordsOneToOne(uniqueCoreTransactions, uniqueThirdPartyTransactions,
                    tpis, rules, glNumberMatchWithStatementAccount, processingDate);

            Set<String> matchedThirdPartyRrns = new HashSet<>(matchResult.coreToThirdParty.values());
            for (Map.Entry<String, Transactions> entry : uniqueCoreTransactions.entrySet()) {
                if (!matchResult.coreToThirdParty.containsKey(entry.getKey())) {
                    unmatchedCore.add(entry.getValue());
                }
            }

            for (Map.Entry<String, Transactions> entry : uniqueThirdPartyTransactions.entrySet()) {
                if (!matchedThirdPartyRrns.contains(entry.getKey())) {
                    unmatchedThirdParty.add(entry.getValue());
                }
            }

            unmatchedCore.addAll(coreDuplicates);
            unmatchedThirdParty.addAll(thirdPartyDuplicates);
        }

        if (!unmatchedCore.isEmpty() || !unmatchedThirdParty.isEmpty()) {
            reconStatusService.classifyRecords(unmatchedCore, unmatchedThirdParty, moduleType.getId());
        }

        Map<String, Transactions> allCoreTransactions = new HashMap<>(uniqueCoreTransactions);
        coreDuplicates.forEach(txn -> {
            if (txn.getRrn() != null) {
                allCoreTransactions.putIfAbsent(txn.getRrn(), txn);
            }
        });

        Map<String, Transactions> allThirdPartyTransactions = new HashMap<>(uniqueThirdPartyTransactions);
        thirdPartyDuplicates.forEach(txn -> {
            if (txn.getRrn() != null) {
                allThirdPartyTransactions.putIfAbsent(txn.getRrn(), txn);
            }
        });

        keepVariance(matchResult, allCoreTransactions, allThirdPartyTransactions);

        audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.SUCCESS,
                Map.of("Initiating reconciliation date " + processingDate + " For Module", moduleType.getModuleName()),
                "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());

        return persistResults(moduleType, gls, allCoreTransactions, allThirdPartyTransactions, matchResult, processingDate, unmatchedCore, unmatchedThirdParty);
    }


    private MatchResult processManyToMany(Map<String, Transactions> coreMap,
                                          Map<String, Transactions> thirdPartyMap,
                                          List<TransactionPairIdentifier> tpis,
                                          List<MatchingRuleConfig> rules,
                                          List<Transactions> coreDuplicates,
                                          List<Transactions> thirdPartyDuplicates,
                                          boolean glNumberMatchWithStatementAccount,
                                          Date processingDate) {

        Map<String, Transactions> uniqueCoreTxns = new HashMap<>();
        Map<String, Transactions> uniqueThirdPartyTxns = new HashMap<>();

        for (Map.Entry<String, Transactions> entry : coreMap.entrySet()) {
            if (!coreDuplicates.contains(entry.getValue())) {
                uniqueCoreTxns.put(entry.getKey(), entry.getValue());
            }
        }

        for (Map.Entry<String, Transactions> entry : thirdPartyMap.entrySet()) {
            if (!thirdPartyDuplicates.contains(entry.getValue())) {
                uniqueThirdPartyTxns.put(entry.getKey(), entry.getValue());
            }
        }

        MatchResult oneToOneResult = matchRecordsOneToOne(uniqueCoreTxns, uniqueThirdPartyTxns,
                tpis, rules, glNumberMatchWithStatementAccount, processingDate);

        Set<String> matchedCoreRrns = oneToOneResult.coreToThirdParty.keySet();
        Set<String> matchedThirdPartyRrns = new HashSet<>(oneToOneResult.coreToThirdParty.values());

        Map<String, List<Transactions>> coreCombinedMap = buildRrnGroupMap(coreMap, matchedCoreRrns, coreDuplicates);
        Map<String, List<Transactions>> thirdPartyCombinedMap = buildRrnGroupMap(thirdPartyMap, matchedThirdPartyRrns, thirdPartyDuplicates);

        BigDecimal tolerance = BigDecimal.ZERO;
        if (!rules.isEmpty()) {
            MatchingRuleConfig ruleConfig = rules.get(0);
            tolerance = ruleConfig.getTolerance() != null ? ruleConfig.getTolerance() :
                    (coreMap.isEmpty() ? BigDecimal.ZERO : coreMap.values().iterator().next().getGlMaintenance().getTolerance());
        }

        MatchResult manyToManyResult = findManyToManyMatches(coreCombinedMap, thirdPartyCombinedMap, glNumberMatchWithStatementAccount, processingDate, tolerance);

        return combineMatchResults(oneToOneResult, manyToManyResult);
    }

    private static class MatchResult {
        final Map<String, String> coreToThirdParty = new HashMap<>();
        final Map<String, String> matchedByRule = new HashMap<>();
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
                                             List<TransactionPairIdentifier> tpis,
                                             List<MatchingRuleConfig> rules,
                                             boolean glNumberMatchWithStatementAccount,
                                             Date processingDate) {

        MatchResult result = new MatchResult();
        Set<String> matchedTpRrns = new HashSet<>();

        for (Map.Entry<String, Transactions> entry : uniqueCoreTxns.entrySet()) {
            Transactions coreTxn = entry.getValue();

            Optional<Transactions> matchedThirdParty = findPairer(coreTxn, uniqueThirdPartyTxns, tpis);

            if(matchedThirdParty.isPresent()) {
                Transactions thirdPartyTxn = matchedThirdParty.get();
                if (matchedTpRrns.contains(thirdPartyTxn.getRrn())){
                    continue;
                }
                matchedTpRrns.add(thirdPartyTxn.getRrn());

                boolean allRulesPass = applyAllRules(coreTxn, thirdPartyTxn, rules);

                if (!allRulesPass) {
                    markAsException(coreTxn, coreTxn.getGlMaintenance(), SourceType.SOURCE, processingDate, "One or more validation rules failed");
                    continue;
                }

                GlMaintenance coreGl = coreTxn.getGlMaintenance();
                if (!checkAllTolerances(coreTxn, thirdPartyTxn, rules, coreGl)) {
                    markAsException(coreTxn, coreGl, SourceType.SOURCE, processingDate, "Amount tolerance exceeded");
                    continue;
                }

                GlMaintenance thirdPartyGl = thirdPartyTxn.getGlMaintenance();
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

                result.coreToThirdParty.put(coreTxn.getRrn(), thirdPartyTxn.getRrn());
                result.matchedByRule.put(coreTxn.getRrn(), getMatchingRuleName(tpis, coreTxn, thirdPartyTxn));
//                uniqueThirdPartyTxns.remove(thirdPartyTxn.getRrn());
                trackVarianceForMatch(coreTxn, thirdPartyTxn, coreGl, thirdPartyGl);

            } else {
                markAsException(coreTxn, coreTxn.getGlMaintenance(), SourceType.SOURCE, processingDate,
                        "No pairer found");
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
                                tpi.getValue(), tpi.getPairGroup());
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
                    rule.getValue(), rule.getPairGroup());

            if (!rulePasses) {
                return false;
            }
        }
        return true;
    }

    private boolean checkAllTolerances(Transactions coreTxn, Transactions thirdPartyTxn,
                                       List<MatchingRuleConfig> rules, GlMaintenance coreGl) {

        for (MatchingRuleConfig rule : rules) {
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
        transaction.setStatus(CONSTANTS.EXCEPTION);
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
                    tpi.getValue(), tpi.getPairGroup())) {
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

    private Map<String, List<Transactions>> buildRrnGroupMap(Map<String, Transactions> transactionMap,
                                                             Set<String> matchedRrns,
                                                             List<Transactions> duplicateTransactions) {

        Map<String, List<Transactions>> rrnGroupMap = new HashMap<>();

        for (Map.Entry<String, Transactions> entry : transactionMap.entrySet()) {
            String rrn = entry.getKey();
            Transactions txn = entry.getValue();

            boolean isUnmatched = !matchedRrns.contains(rrn);
            boolean isDuplicate = duplicateTransactions.contains(txn);

            if ((isUnmatched || isDuplicate) && rrn != null) {
                rrnGroupMap.computeIfAbsent(rrn.trim(), k -> new ArrayList<>()).add(txn);
            }
        }

        return rrnGroupMap;
    }

    private MatchResult findManyToManyMatches(Map<String, List<Transactions>> coreCombinedMap,
                                              Map<String, List<Transactions>> thirdPartyCombinedMap,
                                              boolean glNumberMatchWithStatementAccount,
                                              Date processingDate,
                                              BigDecimal tolerance) {

        MatchResult matchResult = new MatchResult();

        for (String rrn : coreCombinedMap.keySet()) {
            if (thirdPartyCombinedMap.containsKey(rrn)) {
                List<Transactions> coreGroup = coreCombinedMap.get(rrn);
                List<Transactions> thirdPartyGroup = thirdPartyCombinedMap.get(rrn);

                if (groupAmountsMatch(coreGroup, thirdPartyGroup, tolerance)) {
                    markManyToManyAsMatched(coreGroup, thirdPartyGroup, matchResult,
                            glNumberMatchWithStatementAccount, processingDate);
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
                                         MatchResult matchResult,
                                         boolean glNumberMatchWithStatementAccount,
                                         Date processingDate) {

        Set<String> matchedThirdPartyRrns = new HashSet<>(matchResult.coreToThirdParty.values());
        List<Transactions> availableThirdPartyGroup = new ArrayList<>(thirdPartyGroup);

        for (Transactions core : coreGroup) {
            if (matchResult.coreToThirdParty.containsKey(core.getRrn())) continue;

            Transactions matchedTp = null;
            Iterator<Transactions> thirdPartyIterator = availableThirdPartyGroup.iterator();
            while (thirdPartyIterator.hasNext()) {
                Transactions thirdParty = thirdPartyIterator.next();
                if(matchedThirdPartyRrns.contains(thirdParty.getRrn())) continue;

                GlMaintenance coreGl = core.getGlMaintenance();
                GlMaintenance thirdPartyGl = thirdParty.getGlMaintenance();

                if (glNumberMatchWithStatementAccount && coreGl != null && thirdPartyGl != null) {
                    ReconHelperMethods.Validator validator = helperMethods.validator(core, thirdParty, coreGl, thirdPartyGl);
                    if (!validator.isValid()) {
                        markAsException(core, coreGl, SourceType.SOURCE, processingDate, validator.errorDescription());
                        markAsException(thirdParty, thirdPartyGl, SourceType.DESTINATION, processingDate, validator.errorDescription());
                        thirdPartyIterator.remove();
                        continue;
                    }
                }
                matchedTp = thirdParty;
                break;
            }

            if (matchedTp != null) {
                GlMaintenance coreGl = core.getGlMaintenance();
                GlMaintenance thirdPartyGl = matchedTp.getGlMaintenance();

                if (coreGl != null && core.getTranAmount() != null && core.getTranType() != null) {
                    varianceTracking.recordMatchedTxn(coreGl, core.getTranType(), core.getTranAmount());
                }
                if (thirdPartyGl != null && matchedTp.getTranAmount() != null && matchedTp.getTranType() != null) {
                    varianceTracking.recordMatchedTxn(thirdPartyGl, matchedTp.getTranType(), matchedTp.getTranAmount());
                }

                matchResult.coreToThirdParty.putIfAbsent(core.getRrn(), matchedTp.getRrn());
                matchResult.matchedByRule.putIfAbsent(core.getRrn(), "MANY_TO_MANY_RRN_MATCH");

                matchedThirdPartyRrns.add(matchedTp.getRrn());
                availableThirdPartyGroup.remove(matchedTp);
            }
        }
    }

    private MatchResult combineMatchResults(MatchResult matchResult1, MatchResult matchResult2) {
        MatchResult combined = new MatchResult();
        matchResult1.coreToThirdParty.forEach(combined.coreToThirdParty::putIfAbsent);
        matchResult1.matchedByRule.forEach(combined.matchedByRule::putIfAbsent);
        matchResult2.coreToThirdParty.forEach(combined.coreToThirdParty::putIfAbsent);
        matchResult2.matchedByRule.forEach(combined.matchedByRule::putIfAbsent);
        return combined;
    }
    protected ReconciliationResult persistResults(
            ModuleType moduleType,
            List<GlMaintenance> gls,
            Map<String, Transactions> coreTransactionsMap,
            Map<String, Transactions> thirdPartyTransactionsMap,
            MatchResult matchResult,
            Date processingDate,
            List<Transactions> unmatchedCore,
            List<Transactions> unmatchedThirdParty) {

        List<MatchedPair> matchedPairs = new ArrayList<>();
        List<Transactions> transactionsToPersist = new ArrayList<>();
        List<ExceptionRecord> coreExceptions = new ArrayList<>();
        List<ExceptionRecord> thirdPartyExceptions = new ArrayList<>();

        Map<Long, GlStatistics> glStats = new HashMap<>();
        gls.forEach(gl -> glStats.put(gl.getId(), new GlStatistics()));

        long persistenceStartTime = System.currentTimeMillis();
        log.info("Persisting cross-GL reconciliation results for module: {}", moduleType.getModuleName());

        int BATCH_SIZE = 10000;

        for (Map.Entry<String, String> entry : matchResult.coreToThirdParty.entrySet()) {
            String coreRrn = entry.getKey();
            String thirdPartyRrn = entry.getValue();
            String rule = matchResult.matchedByRule.get(coreRrn);

            Transactions coreTxn = coreTransactionsMap.get(coreRrn);
            Transactions thirdPartyTxn = thirdPartyTransactionsMap.get(thirdPartyRrn);

            if (coreTxn == null || thirdPartyTxn == null) {
                log.warn("Matched pair has null transaction: core={}, thirdParty={}", coreRrn, thirdPartyRrn);
                continue;
            }

            GlMaintenance coreGl = coreTxn.getGlMaintenance();
            GlMaintenance thirdPartyGl = thirdPartyTxn.getGlMaintenance();

            buildMatchedTransaction(coreTxn, coreGl, SourceType.SOURCE, processingDate, rule);
            buildMatchedTransaction(thirdPartyTxn, thirdPartyGl, SourceType.DESTINATION, processingDate, rule);

            transactionsToPersist.add(coreTxn);
            transactionsToPersist.add(thirdPartyTxn);
            matchedPairs.add(MatchedPair.from(coreTxn, thirdPartyTxn, rule));

            glStats.get(coreGl.getId()).incrementMatches();
            glStats.get(thirdPartyGl.getId()).incrementMatches();

            if (transactionsToPersist.size() >= BATCH_SIZE) {
                saveBatchTransactions(transactionsToPersist);
                transactionsToPersist.clear();
            }
        }

        for (Transactions exceptionTransaction : unmatchedCore) {
            GlMaintenance gl = exceptionTransaction.getGlMaintenance();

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
            GlMaintenance gl = exceptionTransaction.getGlMaintenance();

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

//        List<ReconciliationResult> individualGlResults = gls.stream()
//                .map(gl -> ReconciliationResult.fromGlStatistics(gl, glStats.get(gl.getId()), processingDate))
//                .toList();

        return new ReconSuccess("Reconciliation completed successfully.", "RECON_SUCCESS");


    }

    private void saveBatchTransactions(List<Transactions> transactions) {
        if (transactions.isEmpty()) return;
        for (Transactions transaction : transactions) {
            entityManager.persist(transaction);///////
        }
        entityManager.flush();
        entityManager.clear();
    }

    private void buildMatchedTransaction(Transactions original, GlMaintenance gl, SourceType side, Date reconDate, String matchingRule) {
        boolean isOutstanding = original.getReconDate() != null && !original.getReconDate().equals(reconDate) && original.getMatchDate() == null;
        original.setGlMaintenance(gl);
        original.setSource(side);
        original.setStatus(CONSTANTS.MATCH);
        if (!isOutstanding) original.setReconDate(reconDate);
        original.setMatchDate(new Date());
        original.setDescription(String.format("Matched via rule: %s | Original RRN: %s", matchingRule, original.getRrn()));
        original.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
    }

    private void buildExceptionTransaction(Transactions original, GlMaintenance gl,
                                           SourceType side, Date reconDate) {
        original.setGlMaintenance(gl);
        original.setSource(side);
        if (original.getStatus() == null) {
            original.setStatus(CONSTANTS.PENDING);
        }
        original.setReconDate(reconDate);

        if (original.getExceptionReason() == null) {
            original.setExceptionReason("Unmatched");
        }

        if (original.getDescription() == null || original.getDescription().isEmpty()) {
            original.setDescription(
                    "UNMATCHED: " + original.getExceptionReason() +
                            " | Original RRN: " + original.getRrn()
            );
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
                case "solid" -> transaction.getSolId();
                case "tranamount" -> transaction.getTranAmount();
                case "feeamount" -> transaction.getFeeAmount();
                case "trantype" -> transaction.getTranType();
                case "tranid" -> transaction.getTranId();
                case "trandate" -> transaction.getTranDate();
                case "valuedate" -> transaction.getValueDate();
                case "recondate" -> transaction.getReconDate();
                case "matchdate" -> transaction.getMatchDate();
                case "tranremarks" -> transaction.getTranRemarks();
                case "exceptionreason" -> transaction.getExceptionReason();
                case "tranparticular" -> transaction.getTranParticular();
                case "source" -> transaction.getSource();
                case "statementaccount" -> transaction.getStatementAccount();
                case "glaccount" -> transaction.getGlAccount();
                case "customeraccount" -> transaction.getCustomerAccount();
                case "phonenumber" -> transaction.getPhoneNumber();
                case "cardnumber" -> transaction.getCardNumber();
                case "status" -> transaction.getStatus();
                case "description" -> transaction.getDescription();

                case "branch" -> transaction.getBranch();
                case "commissionamount" -> transaction.getCommissionAmount();
                case "fxamount" -> transaction.getFxAmount();
                case "agentcode" -> transaction.getAgentCode();
                case "refnum" -> transaction.getRefNum();
                case "tranparticular2" -> transaction.getTranParticular2();
                case "totalamount" -> transaction.getTotalAmount();
                case "refcurrency" -> transaction.getRefCurrency();
                case "accountcurrency" -> transaction.getAccountCurrency();
                case "transactioncurrency" -> transaction.getTransactionCurrency();
                case "rate" -> transaction.getRate();
                case "channel" -> transaction.getChannel();
                case "invoiceid" -> transaction.getInvoiceId();
                case "consumerid" -> transaction.getConsumerId();
                case "traneventcode" -> transaction.getTranEventCode();
                case "paymenttrackingid" -> transaction.getPaymentTrackingId();
                case "transtatus" -> transaction.getTranStatus();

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

    private void keepVariance(MatchResult matchResult,
                              Map<String, Transactions> coreTransactionsMap,
                              Map<String, Transactions> thirdPartyTransactionsMap) {

        if (matchResult == null) return;

        for (Map.Entry<String, String> entry : matchResult.coreToThirdParty.entrySet()) {
            String coreRrn = entry.getKey();
            String thirdPartyRrn = entry.getValue();

            Transactions coreTxn = coreTransactionsMap.get(coreRrn);
            Transactions thirdPartyTxn = thirdPartyTransactionsMap.get(thirdPartyRrn);

            if (coreTxn != null && coreTxn.getGlMaintenance() != null && coreTxn.getTranAmount() != null) {
                varianceTracking.recordMatchedTxn(coreTxn.getGlMaintenance(),
                        coreTxn.getTranType(), coreTxn.getTranAmount());
            }

            if (thirdPartyTxn != null && thirdPartyTxn.getGlMaintenance() != null && thirdPartyTxn.getTranAmount() != null) {
                varianceTracking.recordMatchedTxn(thirdPartyTxn.getGlMaintenance(),
                        thirdPartyTxn.getTranType(), thirdPartyTxn.getTranAmount());
            }
        }
    }
}