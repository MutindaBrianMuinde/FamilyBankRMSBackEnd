package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.*;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.DuplicateKeysIdentifier;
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
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidConfigException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
    private final TransactionsRepository transactionsRepository;
    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ReconciliationResult executeReconciliation(Long moduleTypeId, String processingDateStr) throws Exception {
        long executionStartTime = System.currentTimeMillis();
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow();
        Date reconDate = helperMethods.parseProcessingDate(processingDateStr);
        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId);
        if (!lockRegistry.tryAcquire(lockKey)) {
            throw new ResourceNotFoundException("Reconciliation already running for Module " + moduleType.getModuleName() + " Please try again later");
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

            ValidationOutcome validationOutcome;
            try {
                validationOutcome = checkEngineConfigs(matchingConfig);
            } catch (InvalidConfigException e) {
                long executionEndTime = System.currentTimeMillis();
                long executionDuration = executionEndTime - executionStartTime;
                for (GlMaintenance gl : gls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, false, e.getMessage());
                }
                throw e;
            }

            List<TransactionPairIdentifier> tpis = validationOutcome.activeTpis;
            List<MatchingRuleConfig> mrcs = validationOutcome.activeMrcs;
            DuplicateKeysIdentifier dupConfig = validationOutcome.dupConfig;


            log.info("Found {} GLs, {} TPIs and {} MRCs for module", gls.size(), tpis.size(), mrcs.size());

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

            boolean isCoreCombined = Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles());
            boolean isThirdPartyCombined = Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles());

            helperMethods.getRecords(validatedGls, processingDateStr, processingDate, allCoreRecords, allThirdPartyRecords,isCoreCombined, isThirdPartyCombined, moduleTypeId);
            allCoreRecords.forEach(this::normalizeAmount);
            allThirdPartyRecords.forEach(this::normalizeAmount);

            List<Transactions> chargesCore = new ArrayList<>();
            List<Transactions> chargesThirdParty = new ArrayList<>();

            allCoreRecords = allCoreRecords.stream()
                    .filter(txn -> {
                        boolean isCharge = CONSTANTS.CHARGE.equalsIgnoreCase(txn.getStatus());
                        if (isCharge) chargesCore.add(txn);
                        return !isCharge;
                    })
                    .collect(Collectors.toList());


            allThirdPartyRecords = allThirdPartyRecords.stream()
                    .filter(txn -> {

                        boolean isCharge = CONSTANTS.CHARGE.equalsIgnoreCase(txn.getStatus());
                        if (isCharge) chargesThirdParty.add(txn);
                        return !isCharge;
                    })
                    .collect(Collectors.toList());

            log.info(".........................................................................");


            /// //Seperate duplicates and unique records
            int coreSize = allCoreRecords.size();
            int tpSize = allThirdPartyRecords.size();
            String createdBy = subsidiaryConfigImpl.getFullNameOrEmail();
            Map<String, Transactions> uniqueCore = new ConcurrentHashMap<>((int) (coreSize * 0.75f + 1));
            Map<String, Transactions> uniqueThirdParty = new ConcurrentHashMap<>((int) (tpSize * 0.75f + 1));
            List<Transactions> coreDuplicates = new CopyOnWriteArrayList<>();
            List<Transactions> thirdPartyDuplicates = new CopyOnWriteArrayList<>();

            List<String> coreColumns = (dupConfig != null && Boolean.TRUE.equals(dupConfig.getStatus()))
                    ? dupConfig.getSourceColumns() : List.of();
            List<String> tpColumns = (dupConfig != null && Boolean.TRUE.equals(dupConfig.getStatus()))
                    ? dupConfig.getDestinationColumns() : List.of();

            final Function<Transactions, String> coreKeyFn = coreColumns.isEmpty() ? null :
                    txn -> {
                        var sb = new StringBuilder(96);
                        boolean first = true;
                        for (String col : coreColumns) {
                            Object val = getFieldValue(txn, col);
                            String s = (val == null) ? "" : val.toString().trim().toUpperCase();
                            if (!first) sb.append('\u001E');
                            sb.append(s);
                            first = false;
                        }
                        return sb.isEmpty() ? null : sb.toString();
                    };

            final Function<Transactions, String> tpKeyFn = tpColumns.isEmpty() ? null :
                    txn -> {
                        var sb = new StringBuilder(96);
                        boolean first = true;
                        for (String col : tpColumns) {
                            Object val = getFieldValue(txn, col);
                            String s = (val == null) ? "" : val.toString().trim().toUpperCase();
                            if (!first) sb.append('\u001E');
                            sb.append(s);
                            first = false;
                        }
                        return sb.isEmpty() ? null : sb.toString();
                    };


            Map<String, List<Transactions>> coreGroups = new HashMap<>((int) (coreSize * 0.6f + 1), 0.9f);
            if (coreKeyFn != null) {
                Date finalProcessingDate1 = processingDate;
                coreGroups = allCoreRecords.parallelStream()
                        .peek(txn -> {
                            txn.setStatus(CONSTANTS.PENDING);
                            txn.setSource(SourceType.SOURCE);
                            if (txn.getReconDate() == null) {
                                txn.setReconDate(finalProcessingDate1);
                            }
                            txn.setCreatedBy(createdBy);
                        })
                        .filter(txn -> {
                            String key = coreKeyFn.apply(txn);
                            return key != null;
                        })
                        .collect(Collectors.groupingByConcurrent(
                                coreKeyFn,
                                ConcurrentHashMap::new,
                                Collectors.toList()
                        ));
            }

            coreDuplicates = coreGroups.values().parallelStream()
                    .filter(group -> group.size() > 1)
                    .flatMap(List::stream)
                    .collect(Collectors.toList());

            coreGroups.values().parallelStream()
                    .filter(group -> group.size() == 1)
                    .forEach(group -> {
                        Transactions t = group.getFirst();
                        assert coreKeyFn != null;
                        String dupKey = coreKeyFn.apply(t);
                        if (dupKey != null) {
                            uniqueCore.put(dupKey, t);
                        }
                    });



            Map<String, List<Transactions>> tpGroups = new HashMap<>((int) (tpSize * 0.6f + 1), 0.9f);
            if (tpKeyFn != null) {
                Date finalProcessingDate = processingDate;
                tpGroups = allThirdPartyRecords.parallelStream()
                        .peek(txn -> {
                            txn.setStatus(CONSTANTS.PENDING);
                            txn.setSource(SourceType.DESTINATION);
                            if (txn.getReconDate() == null) {
                                txn.setReconDate(finalProcessingDate);
                            }
                            txn.setCreatedBy(createdBy);
                        })
                        .filter(txn -> {
                            String key = tpKeyFn.apply(txn);
                            return key != null;
                        })
                        .collect(Collectors.groupingByConcurrent(
                                tpKeyFn,
                                ConcurrentHashMap::new,
                                Collectors.toList()
                        ));
            }


            thirdPartyDuplicates = tpGroups.values().parallelStream()
                    .filter(group -> group.size() > 1)
                    .flatMap(List::stream)
                    .collect(Collectors.toList());

            tpGroups.values().parallelStream()
                    .filter(group -> group.size() == 1)
                    .forEach(group -> {
                        Transactions t = group.getFirst();
                        assert tpKeyFn != null;
                        String dupKey = tpKeyFn.apply(t);
                        if (dupKey != null) {
                            uniqueThirdParty.put(dupKey, t);
                        }
                    });




            log.info("Total data - Core: {}, ThirdParty: {}", coreSize, tpSize);
            log.info("Unique - Core: {}, ThirdParty: {}", uniqueCore.size(), uniqueThirdParty.size());
            log.info("Duplicates - Core: {}, ThirdParty: {}", coreDuplicates.size(), thirdPartyDuplicates.size());

            if (uniqueCore.isEmpty() && uniqueThirdParty.isEmpty() &&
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
                ReconciliationResult result = reconcile(moduleType, gls,
                        uniqueCore, uniqueThirdParty,
                        coreDuplicates, thirdPartyDuplicates, tpis, mrcs, processingDate,
                        coreKeyFn, tpKeyFn, chargesCore, chargesThirdParty);
                reconciliationSuccess = true;
                varianceTracking.persistAllVariances(validatedGls, processingDate);
                return result;
            } catch (Exception e) {
                reconciliationSuccess = false;
                audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.FAILED,
                        Map.of("Initiating reconciliation date " + processingDate + " For Module", moduleType.getModuleName()),
                        "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());
                throw new RuntimeException("The engine has failed, please contact your system admin for assistance" + e);
            }

        } finally {
            long executionEndTime = System.currentTimeMillis();
            long executionDuration = executionEndTime - executionStartTime;
            if (processingDate != null && validatedGls != null && !validatedGls.isEmpty()) {
                for (GlMaintenance gl : validatedGls) {
                    reconMgtService.saveExecutionDetails(gl, processingDate, executionDuration, reconciliationSuccess,
                            reconciliationSuccess ? "Success" : "Failed");
                }
            }
            varianceTracking.cleanUp();
            lockRegistry.release(lockKey);
        }
    }

    public ValidationOutcome checkEngineConfigs(MatchingConfig matchingConfig) throws InvalidConfigException {
        if (matchingConfig == null) {
            throw new InvalidConfigException("MatchingConfig is null—cannot proceed with reconciliation.");
        }
        List<TransactionPairIdentifier> activeTpis = Optional.ofNullable(matchingConfig.getTransactionPairIdentifiers())
                .orElse(Collections.emptyList())
                .stream()
                .filter(tpi -> Boolean.TRUE.equals(tpi.getStatus()))
                .sorted(Comparator.comparingLong(TransactionPairIdentifier::getId))
                .collect(Collectors.toList());

        if (activeTpis.isEmpty()) {
            throw new InvalidConfigException("Pairing is impossible, Please configure atleast one active TPI.");
        }

        List<MatchingRuleConfig> activeMrcs = Optional.ofNullable(matchingConfig.getMatchingRuleConfigs())
                .orElse(Collections.emptyList())
                .stream()
                .filter(mrc -> Boolean.TRUE.equals(mrc.getStatus()))
                .sorted(Comparator.comparingInt(MatchingRuleConfig::getPriority))
                .collect(Collectors.toList());

        boolean assumeMatchesWithoutRules = activeMrcs.isEmpty();
        if (assumeMatchesWithoutRules) {
            log.warn("No active mrcs found, pairs identified will be assumed to be matches");
        }
        DuplicateKeysIdentifier dupConfig = matchingConfig.getDuplicateKeysIdentifier();
        if (dupConfig == null || !Boolean.TRUE.equals(dupConfig.getStatus())) {
            throw new InvalidConfigException("System cannot seperate duplicates from unique transactions, please configure one identifier");
        }

        return new ValidationOutcome(activeTpis, activeMrcs, dupConfig);
    }


    private ReconciliationResult reconcile(ModuleType moduleType, List<GlMaintenance> gls,
                                           Map<String, Transactions> uniqueCoreTransactions,
                                           Map<String, Transactions> uniqueThirdPartyTransactions,
                                           List<Transactions> coreDuplicates,
                                           List<Transactions> thirdPartyDuplicates,
                                           List<TransactionPairIdentifier> tpis,
                                           List<MatchingRuleConfig> rules,
                                           Date processingDate,
                                           Function<Transactions, String> coreKeyFn,
                                           Function<Transactions, String> tpKeyFn,
                                           List<Transactions> chargesCore,
                                           List<Transactions> chargesThirdParty) {

        for (GlMaintenance gl : gls) {
            varianceTracking.trackPerGl(gl);
        }

        boolean hasManyToManyMatching = Boolean.TRUE.equals(moduleType.getHasManyToManyMatching());
        boolean glNumberMatchWithStatementAccount = Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount());

        MatchResult matchResult;
        List<Transactions> unmatchedCore = new ArrayList<>();
        List<Transactions> unmatchedThirdParty = new ArrayList<>();
        Map<String, Transactions> allCoreTransactionsByDupKey;
        Map<String, Transactions> allThirdPartyTransactionsByDupKey;
        if (hasManyToManyMatching) {
            allCoreTransactionsByDupKey = new ConcurrentHashMap<>(uniqueCoreTransactions);
            Map<String, Transactions> finalAllCoreTransactionsByDupKey = allCoreTransactionsByDupKey;
            coreDuplicates.forEach(txn -> {
                String key = coreKeyFn.apply(txn);
                if(key != null) finalAllCoreTransactionsByDupKey.putIfAbsent(key, txn);
            });

            allThirdPartyTransactionsByDupKey = new ConcurrentHashMap<>(uniqueThirdPartyTransactions);
            Map<String, Transactions> finalAllThirdPartyTransactionsByDupKey = allThirdPartyTransactionsByDupKey;
            thirdPartyDuplicates.forEach(txn ->  {
                String key = tpKeyFn.apply(txn);
                if(key != null) finalAllThirdPartyTransactionsByDupKey.putIfAbsent(key, txn);
            });

            matchResult = processManyToMany(allCoreTransactionsByDupKey, allThirdPartyTransactionsByDupKey, tpis, rules,
                    coreDuplicates, thirdPartyDuplicates, glNumberMatchWithStatementAccount, processingDate, tpKeyFn);
            Set<String> matchedCoreKeys = matchResult.coreToThirdParty.keySet();
            Set<String> matchedThirdPartyKeys = new HashSet<>(matchResult.coreToThirdParty.values());
            allCoreTransactionsByDupKey.forEach((key, txn) -> {
                if (!matchedCoreKeys.contains(key)) unmatchedCore.add(txn);
            });

            allThirdPartyTransactionsByDupKey.forEach((key, txn) -> {
                if (!matchedThirdPartyKeys.contains(key)) unmatchedThirdParty.add(txn);
            });


        } else {
            matchResult = matchRecordsOneToOne(uniqueCoreTransactions, uniqueThirdPartyTransactions,
                    tpis, rules, glNumberMatchWithStatementAccount, processingDate, tpKeyFn);

            Set<String> matchedThirdPartyKeys = new HashSet<>(matchResult.coreToThirdParty.values());
            uniqueCoreTransactions.forEach((key, txn) -> {
                if (!matchResult.coreToThirdParty.containsKey(key)) unmatchedCore.add(txn);
            });

            uniqueThirdPartyTransactions.forEach((key, txn) -> {
                if (!matchedThirdPartyKeys.contains(key)) unmatchedThirdParty.add(txn);
            });


            unmatchedCore.addAll(coreDuplicates);
            unmatchedThirdParty.addAll(thirdPartyDuplicates);
        }

        if (!unmatchedCore.isEmpty() || !unmatchedThirdParty.isEmpty()) {
            reconStatusService.classifyRecords(unmatchedCore, unmatchedThirdParty, moduleType.getId());
        }

        allCoreTransactionsByDupKey = new ConcurrentHashMap<>(uniqueCoreTransactions);
        Map<String, Transactions> finalAllCoreTransactionsByDupKey1 = allCoreTransactionsByDupKey;
        coreDuplicates.forEach(txn -> {
            String key = coreKeyFn.apply(txn);
            if (key != null) finalAllCoreTransactionsByDupKey1.putIfAbsent(key, txn);
        });

        allThirdPartyTransactionsByDupKey = new ConcurrentHashMap<>(uniqueThirdPartyTransactions);
        Map<String, Transactions> finalAllThirdPartyTransactionsByDupKey1 = allThirdPartyTransactionsByDupKey;
        thirdPartyDuplicates.forEach(txn -> {
            String key = tpKeyFn.apply(txn);
            if (key != null) finalAllThirdPartyTransactionsByDupKey1.putIfAbsent(key, txn);
        });

//        keepVariance(matchResult, allCoreTransactionsByDupKey, allThirdPartyTransactionsByDupKey);

        audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.SUCCESS,
                Map.of("Initiating reconciliation date " + processingDate + " For Module", moduleType.getModuleName()),
                "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());

        return persistResults(moduleType, allCoreTransactionsByDupKey, allThirdPartyTransactionsByDupKey, matchResult, unmatchedCore, unmatchedThirdParty, chargesCore, chargesThirdParty);
    }


    private MatchResult processManyToMany(Map<String, Transactions> coreMap,
                                          Map<String, Transactions> thirdPartyMap,
                                          List<TransactionPairIdentifier> tpis,
                                          List<MatchingRuleConfig> rules,
                                          List<Transactions> coreDuplicates,
                                          List<Transactions> thirdPartyDuplicates,
                                          boolean glNumberMatchWithStatementAccount,
                                          Date processingDate,
                                          Function<Transactions, String> tpKeyFn) {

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
                tpis, rules, glNumberMatchWithStatementAccount, processingDate, tpKeyFn);


        Set<String> matchedCoreKeys = oneToOneResult.coreToThirdParty.keySet();
        Set<String> matchedThirdPartyKeys = new HashSet<>(oneToOneResult.coreToThirdParty.values());

        Map<String, List<Transactions>> coreCombinedMap = buildRrnGroupMap(coreMap, matchedCoreKeys, coreDuplicates);
        Map<String, List<Transactions>> thirdPartyCombinedMap = buildRrnGroupMap(thirdPartyMap, matchedThirdPartyKeys, thirdPartyDuplicates);

        BigDecimal tolerance = BigDecimal.ZERO;
        if (!rules.isEmpty()) {
            MatchingRuleConfig ruleConfig = rules.getFirst();
            tolerance = ruleConfig.getTolerance() != null ? ruleConfig.getTolerance() :
                    (coreMap.isEmpty() ? BigDecimal.ZERO : coreMap.values().iterator().next().getGlMaintenance().getTolerance());
        }

        MatchResult manyToManyResult = findManyToManyMatches(coreCombinedMap, thirdPartyCombinedMap, glNumberMatchWithStatementAccount, processingDate, tolerance);

        return combineMatchResults(oneToOneResult, manyToManyResult);
    }

    private static class MatchResult {
        final Map<String, String> coreToThirdParty = new ConcurrentHashMap<>();
        final Map<String, String> matchedByRule = new ConcurrentHashMap<>();
    }

    private MatchResult matchRecordsOneToOne(Map<String, Transactions> uniqueCoreTxns,
                                             Map<String, Transactions> uniqueThirdPartyTxns,
                                             List<TransactionPairIdentifier> tpis,
                                             List<MatchingRuleConfig> rules,
                                             boolean glNumberMatchWithStatementAccount,
                                             Date processingDate,
                                             Function<Transactions, String> tpKeyFn) {

        MatchResult result = new MatchResult();
        Map<String, Transactions> availableThirdParty = new ConcurrentHashMap<>(uniqueThirdPartyTxns);

        for (Map.Entry<String, Transactions> entry : uniqueCoreTxns.entrySet()) {
            String coreKey = entry.getKey();
            Transactions coreTxn = entry.getValue();

            Optional<Transactions> matchedThirdParty = findPairer(coreTxn, availableThirdParty, tpis);

            if (matchedThirdParty.isPresent()) {
                Transactions thirdPartyTxn = matchedThirdParty.get();
                String thirdKey = tpKeyFn.apply(thirdPartyTxn);

                if (thirdKey == null) continue;

                availableThirdParty.remove(thirdKey);

                Optional<String> failedField = ruleCheck(coreTxn, thirdPartyTxn, rules);
                if (failedField.isPresent()) {
                    markAsPending(coreTxn, coreTxn.getGlMaintenance(), SourceType.SOURCE, processingDate,
                            "RULE MISMATCH", "Rule mismatch on field: " + failedField.get());
                    continue;
                }

                GlMaintenance coreGl = coreTxn.getGlMaintenance();
                if (!checkAllTolerances(coreTxn, thirdPartyTxn, rules, coreGl)) {
                    markAsPending(coreTxn, coreGl, SourceType.SOURCE, processingDate,
                            "AMOUNT MISMATCH", "Amount tolerance exceeded on column");
                    continue;
                }

                GlMaintenance thirdPartyGl = thirdPartyTxn.getGlMaintenance();
                if (glNumberMatchWithStatementAccount) {
                    ReconHelperMethods.Validator validator =
                            helperMethods.validator(coreTxn, thirdPartyTxn, coreGl, thirdPartyGl);
                    if (!validator.isValid()) {
                        markAsPending(coreTxn, coreGl, SourceType.SOURCE, processingDate,
                                "WRONG_ACCOUNT: " + validator.errorDescription(), null);
                        markAsPending(thirdPartyTxn, thirdPartyGl, SourceType.DESTINATION, processingDate,
                                "WRONG_ACCOUNT: " + validator.errorDescription(), null);
                        continue;
                    }
                }

                result.coreToThirdParty.put(coreKey, thirdKey);
                result.matchedByRule.put(coreKey, getMatchingRuleName(tpis, coreTxn, thirdPartyTxn));
                buildMatchedTransaction(coreTxn, getMatchingRuleName(tpis, coreTxn, thirdPartyTxn), processingDate);
                buildMatchedTransaction(thirdPartyTxn, getMatchingRuleName(tpis, coreTxn, thirdPartyTxn), processingDate);
                trackVarianceForMatch(coreTxn, thirdPartyTxn, coreGl, thirdPartyGl);
            } else {
                markAsPending(coreTxn, coreTxn.getGlMaintenance(), SourceType.SOURCE, processingDate,
                        "PAIRING FAILED", "Pairing failed on : " + tpis.stream().map(TransactionPairIdentifier::getSourceColumn).collect(Collectors.joining(", ")));
            }
        }

        return result;
    }

    private Optional<Transactions> findPairer(Transactions coreTxn,
                                              Map<String, Transactions> uniqueThirdPartyByDupKey,
                                              List<TransactionPairIdentifier> tpis) {

        for (TransactionPairIdentifier tpi : tpis) {
            Optional<Transactions> match = uniqueThirdPartyByDupKey.values().stream()
                    .filter(third -> {
                        Object cv = getFieldValue(coreTxn, tpi.getSourceColumn());
                        Object tv = getFieldValue(third, tpi.getDestinationColumn());
                        return applyOperator(tpi.getOperator(), cv, tv, tpi.getValue(), tpi.getPairGroup());
                    })
                    .findFirst();

            if (match.isPresent()) return match;
        }
        return Optional.empty();
    }


    private Optional<String> ruleCheck(Transactions coreTxn, Transactions thirdPartyTxn, List<MatchingRuleConfig> rules) {
        for (MatchingRuleConfig rule : rules) {
            Object coreValue = getFieldValue(coreTxn, rule.getSourceColumn());
            Object thirdPartyValue = getFieldValue(thirdPartyTxn, rule.getDestinationColumn());

            if (!applyOperator(rule.getOperator(), coreValue, thirdPartyValue, rule.getValue(), rule.getPairGroup())) {
                return Optional.of(rule.getSourceColumn());
            }
        }
        return Optional.empty();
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
            String s = src.toLowerCase();
            String d = dst.toLowerCase();
            return s.contains(d) || d.contains(s);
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

    private void markAsPending(Transactions transaction, GlMaintenance gl,
                               SourceType sourceType, Date processingDate,
                               String exceptionReason, String description) {
        transaction.setStatus(CONSTANTS.PENDING);
        transaction.setExceptionReason(exceptionReason);
        transaction.setDescription(description);
        transaction.setGlMaintenance(gl);
        transaction.setSource(sourceType);
        transaction.setReconDate(processingDate);
        transaction.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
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

    private Map<String, List<Transactions>> buildRrnGroupMap(Map<String, Transactions> transactionMap, Set<String> matchedDupKeys, List<Transactions> duplicateTransactions) {

        Map<String, List<Transactions>> rrnGroupMap = new HashMap<>();

        for (Map.Entry<String, Transactions> entry : transactionMap.entrySet()) {
            String dupKey = entry.getKey();
            Transactions txn = entry.getValue();

            boolean isUnmatched = !matchedDupKeys.contains(dupKey);
            boolean isDuplicate = duplicateTransactions.contains(txn);

            if ((isUnmatched || isDuplicate) && txn.getRrn() != null) {
                String rrn = txn.getRrn().trim();
                rrnGroupMap.computeIfAbsent(rrn, k -> new ArrayList<>()).add(txn);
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
                        markAsPending(core, coreGl, SourceType.SOURCE, processingDate, validator.errorDescription(), null);
                        markAsPending(thirdParty, thirdPartyGl, SourceType.DESTINATION, processingDate, validator.errorDescription(), null);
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
                buildMatchedTransaction(core, "MANY_TO_MANY_RRN_MATCH", processingDate);
                buildMatchedTransaction(matchedTp, "MANY_TO_MANY_RRN_MATCH", processingDate);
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
            Map<String, Transactions> coreTransactionsMap,
            Map<String, Transactions> thirdPartyTransactionsMap,
            MatchResult matchResult,
            List<Transactions> unmatchedCore,
            List<Transactions> unmatchedThirdParty,
            List<Transactions> chargesCore,
            List<Transactions> chargesThirdParty) {


        long persistenceStartTime = System.currentTimeMillis();
        log.info("Persisting cross-GL reconciliation results for module: {}", moduleType.getModuleName());

        int BATCH_SIZE = 20000;

        Map<String, Transactions> coreByRrn = coreTransactionsMap.values().parallelStream()
                .filter(t -> t.getRrn() != null)
                .collect(Collectors.toConcurrentMap(
                        Transactions::getRrn,
                        Function.identity(),
                        (a, b) -> a
                ));

        Map<String, Transactions> thirdPartyByRrn = thirdPartyTransactionsMap.values().parallelStream()
                .filter(t -> t.getRrn() != null)
                .collect(Collectors.toConcurrentMap(
                        Transactions::getRrn,
                        Function.identity(),
                        (a, b) -> a
                ));
        int estimatedSize = (matchResult.coreToThirdParty.size() * 2) +
                unmatchedCore.size() +
                unmatchedThirdParty.size() +
                chargesCore.size() +
                chargesThirdParty.size();

        List<Transactions> allTransactions = new ArrayList<>(estimatedSize);

        List<Transactions> matchedTransactions = matchResult.coreToThirdParty.entrySet().parallelStream()
                .flatMap(entry -> {
                    String coreKey = entry.getKey();
                    String thirdPartyKey = entry.getValue();

                    Transactions coreTxn = coreTransactionsMap.get(coreKey);
                    if (coreTxn == null) {
                        coreTxn = coreByRrn.get(coreKey);
                    }

                    Transactions thirdPartyTxn = thirdPartyTransactionsMap.get(thirdPartyKey);
                    if (thirdPartyTxn == null) {
                        thirdPartyTxn = thirdPartyByRrn.get(thirdPartyKey);
                    }

                    if (coreTxn == null || thirdPartyTxn == null) {
                        log.warn("Matched pair has null transaction: core={}, thirdParty={}", coreKey, thirdPartyKey);
                        return Stream.empty();
                    }

                    return Stream.of(coreTxn, thirdPartyTxn);
                })
                .toList();

        log.info("Collected {} matched transactions", matchedTransactions.size());
        allTransactions.addAll(matchedTransactions);
        allTransactions.addAll(unmatchedCore);
        allTransactions.addAll(unmatchedThirdParty);
        allTransactions.addAll(chargesCore);
        allTransactions.addAll(chargesThirdParty);

        log.info("Total transactions to persist: {}", allTransactions.size());
        saveInBatches(allTransactions, BATCH_SIZE);
        long persistenceEndTime = System.currentTimeMillis();
        long duration = persistenceEndTime - persistenceStartTime;
        log.info("Results persisted in {} ms (~{} records/sec)",
                duration,
                (allTransactions.size() * 1000L) / Math.max(duration, 1));

        return new ReconSuccess("Reconciliation completed successfully.", "RECON_SUCCESS");
    }

    private void saveInBatches(List<Transactions> transactions, int batchSize) {
        if (transactions.isEmpty()) {
            return;
        }

        int totalBatches = (transactions.size() + batchSize - 1) / batchSize;
        log.info("Saving {} transactions in {} batches of {}",
                transactions.size(), totalBatches, batchSize);

        for (int i = 0; i < transactions.size(); i += batchSize) {
            int end = Math.min(i + batchSize, transactions.size());
            List<Transactions> batch = transactions.subList(i, end);

            transactionsRepository.saveAll(batch);
            entityManager.flush();
            entityManager.clear();

            int currentBatch = (i / batchSize) + 1;
            if (currentBatch % 5 == 0 || currentBatch == totalBatches) {
                log.info("Progress: {}/{} batches saved ({} records)",
                        currentBatch, totalBatches, end);
            }
        }
    }


    private void buildMatchedTransaction(Transactions original, String matchingRule, Date processingDate) {
        original.setMatchDate(new Date());
        original.setStatusUpdate(CONSTANTS.MATCH);
        boolean isNewTransaction = original.getReconDate() != null &&
                original.getReconDate().toInstant()
                        .truncatedTo(ChronoUnit.DAYS)
                        .equals(processingDate.toInstant().truncatedTo(ChronoUnit.DAYS));
        if (isNewTransaction) {
            original.setStatus(CONSTANTS.MATCH);
        }
        String desc = String.format("Matched via rule: %s | Original RRN: %s", matchingRule, original.getRrn());

        if (!isNewTransaction) {
            desc += " (carried forward from " + original.getReconDate() + ")";
        }

        original.setDescription(desc);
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

    private Object getFieldValue(Transactions txn, String fieldName) {
        var accessor = getFastFieldAccessor(fieldName);
        return accessor != null ? accessor.apply(txn) : null;
    }

    private final ConcurrentHashMap<String, Function<Transactions, Object>> fieldAccessors = new ConcurrentHashMap<>();

    private Function<Transactions, Object> getFastFieldAccessor(String fieldName) {
        String key = fieldName.toLowerCase();
        return fieldAccessors.computeIfAbsent(key, f -> switch (f) {
            case "rrn"               -> Transactions::getRrn;
            case "solid"             -> Transactions::getSolId;
            case "tranamount"        -> Transactions::getTranAmount;
            case "feeamount"         -> Transactions::getFeeAmount;
            case "trantype"          -> Transactions::getTranType;
            case "tranid"            -> Transactions::getTranId;
            case "trandate"          -> Transactions::getTranDate;
            case "valuedate"         -> Transactions::getValueDate;
            case "recondate"         -> Transactions::getReconDate;
            case "matchdate"         -> Transactions::getMatchDate;
            case "tranremarks"       -> Transactions::getTranRemarks;
            case "exceptionreason"   -> Transactions::getExceptionReason;
            case "tranparticular"    -> Transactions::getTranParticular;
            case "source"            -> Transactions::getSource;
            case "statementaccount"  -> Transactions::getStatementAccount;
            case "glaccount"         -> Transactions::getGlAccount;
            case "customeraccount"   -> Transactions::getCustomerAccount;
            case "phonenumber"       -> Transactions::getPhoneNumber;
            case "cardnumber"        -> Transactions::getCardNumber;
            case "status"            -> Transactions::getStatus;
            case "description"       -> Transactions::getDescription;
            case "branch"            -> Transactions::getBranch;
            case "commissionamount"  -> Transactions::getCommissionAmount;
            case "fxamount"          -> Transactions::getFxAmount;
            case "agentcode"         -> Transactions::getAgentCode;
            case "refnum"            -> Transactions::getRefNum;
            case "tranparticular2"   -> Transactions::getTranParticular2;
            case "totalamount"       -> Transactions::getTotalAmount;
            case "refcurrency"       -> Transactions::getRefCurrency;
            case "accountcurrency"   -> Transactions::getAccountCurrency;
            case "transactioncurrency" -> Transactions::getTransactionCurrency;
            case "rate"              -> Transactions::getRate;
            case "channel"           -> Transactions::getChannel;
            case "invoiceid"         -> Transactions::getInvoiceId;
            case "consumerid"        -> Transactions::getConsumerId;
            case "traneventcode"     -> Transactions::getTranEventCode;
            case "paymenttrackingid" -> Transactions::getPaymentTrackingId;
            case "transtatus"        -> Transactions::getTranStatus;

            default -> {
                if (f.startsWith("column")) {
                    yield txn -> {
                        try {
                            Field fld = Transactions.class.getDeclaredField(f);
                            fld.setAccessible(true);
                            return fld.get(txn);
                        } catch (Exception e) {
                            return switch (f.toUpperCase()) {
                                case "COLUMNA" -> txn.getColumnA();
                                case "COLUMNB" -> txn.getColumnB();
                                case "COLUMNC" -> txn.getColumnC();
                                case "COLUMND" -> txn.getColumnD();
                                case "COLUMNE" -> txn.getColumnE();
                                case "COLUMNF" -> txn.getColumnF();
                                case "COLUMNG" -> txn.getColumnG();
                                case "COLUMNH" -> txn.getColumnH();
                                case "COLUMNI" -> txn.getColumnI();
                                case "COLUMNJ" -> txn.getColumnJ();
                                case "COLUMNK" -> txn.getColumnK();
                                case "COLUMNL" -> txn.getColumnL();
                                case "COLUMNM" -> txn.getColumnM();
                                case "COLUMNN" -> txn.getColumnN();
                                case "COLUMNO" -> txn.getColumnO();
                                case "COLUMNP" -> txn.getColumnP();
                                case "COLUMNQ" -> txn.getColumnQ();
                                case "COLUMNR" -> txn.getColumnR();
                                case "COLUMNS" -> txn.getColumnS();
                                case "COLUMNT" -> txn.getColumnT();
                                case "COLUMNU" -> txn.getColumnU();
                                case "COLUMNV" -> txn.getColumnV();
                                case "COLUMNW" -> txn.getColumnW();
                                case "COLUMNX" -> txn.getColumnX();
                                case "COLUMNY" -> txn.getColumnY();
                                case "COLUMNZ" -> txn.getColumnZ();
                                default -> null;
                            };
                        }
                    };
                }
                yield null;
            }
        });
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

    private void normalizeAmount(Transactions txn) {
        BigDecimal amt = txn.getTranAmount();
        if (amt != null) {
            txn.setTranAmount(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }
        amt = txn.getFeeAmount();
        if (amt != null) {
            txn.setFeeAmount(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }
        amt = txn.getCommissionAmount();
        if (amt != null) {
            txn.setCommissionAmount(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }
        amt = txn.getFxAmount();
        if (amt != null) {
            txn.setFxAmount(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }
        amt = txn.getTotalAmount();
        if (amt != null) {
            txn.setTotalAmount(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }
        amt = txn.getRate();
        if (amt != null) {
            txn.setRate(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }
        amt = txn.getColumnA();
        if (amt != null) {
            txn.setColumnA(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }

        amt = txn.getColumnB();
        if (amt != null) {
            txn.setColumnB(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }

        amt = txn.getColumnC();
        if (amt != null) {
            txn.setColumnC(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }

        amt = txn.getColumnD();
        if (amt != null) {
            txn.setColumnD(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }

        amt = txn.getColumnE();
        if (amt != null) {
            txn.setColumnE(amt.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros());
        }
    }


    public record ValidationOutcome(List<TransactionPairIdentifier> activeTpis, List<MatchingRuleConfig> activeMrcs, DuplicateKeysIdentifier dupConfig) {}
}