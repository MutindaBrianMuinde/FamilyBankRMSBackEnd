package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.ReconEngine.HelperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ExceptionRecord;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.MatchedPair;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.ExceptionReason;
import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository.MatchingRuleConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import static co.ke.emtechhousee.emtr.AuthenticationModule.Security.UserRequestContext.getCurrentUser;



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
    private final ModuleTypeRepo moduleTypeRepo;
    private final UserRepository userRepo;
    private final AuditTrailProvider audit;

    @PersistenceContext
    private EntityManager entityManager;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Transactional(rollbackOn = Exception.class)
    public ReconciliationResult executeReconciliation(Long moduleTypeId, String processingDateStr) throws Exception {
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow();
        String lockKey = ReconHelperMethods.buildLockKey(moduleTypeId, processingDateStr);
        if (!lockRegistry.tryAcquire(lockKey)) {
            throw new IllegalStateException("Reconciliation already running for Module " + moduleTypeId + " and date " + processingDateStr);
        }

        try {
            log.info("Reconciliation started for module={}, date={}", moduleTypeId, processingDateStr);
            audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.SUCCESS, Map.of("Initiating recociliation date " + processingDateStr + " For Module" , moduleType.getModuleName()), "Initiated by: " + getFullNameOrEmail());

            Date processingDate = helperMethods.parseProcessingDate(processingDateStr);
            String executionTs = helperMethods.now();

            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
            if (gls.isEmpty()) {
                return ReconciliationResult.noGlsUnderModule(moduleTypeId, processingDateStr);
            }
            log.info("Found {} GLs under this module: {}", gls.size(), gls.stream().map(GlMaintenance::getGlName).collect(Collectors.toList()));
            List<MatchingRuleConfig> rules = matchingRuleConfigRepository.findActiveRulesByModuleTypeOrderByPriorityAsc(moduleTypeId);
            if (rules.isEmpty()) {
                return ReconciliationResult.noRulesConfigured(moduleTypeId,processingDateStr, executionTs);
            }
            log.info("Found {} GLs and {} rules for module", gls.size(), rules.size());

            List<GlMaintenance> validatedGls = new ArrayList<>();
            for (GlMaintenance gl : gls) {
                GlMaintenance validatedGl = validateAndLoadGl(gl.getId());
                if (validatedGl == null) {
                    return ReconciliationResult.glNotEligible(gl.getId(), processingDateStr);
                }
                if (validatedGl.getProcessType() != GlMaintenance.ProcessType.RECONCILIATION) {
                    return ReconciliationResult.skippedNotReconGl(gl.getId(),gl.getGlName(), processingDateStr);
                }
                validatedGls.add(validatedGl);
            }

            List<Transactions> allCoreRecords = new ArrayList<>();
            List<Transactions> allThirdPartyRecords = new ArrayList<>();
            Map<Transactions, GlMaintenance> transactionsGlMap = new HashMap<>();

            boolean isCoreCombined = Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles());
            boolean isThirdPartyCombined = Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles());

            if(isCoreCombined || isThirdPartyCombined) {
                helperMethods.processCombinedFiles(validatedGls, moduleType, processingDate, allCoreRecords, allThirdPartyRecords, transactionsGlMap);
            } else {

                for (GlMaintenance glMaintenance : validatedGls) {
                    List<Transactions> coreRecords = Optional.ofNullable(dataService.getCoreTips(glMaintenance.getId(), processingDate))
                            .orElse(Collections.emptyList());
                    List<Transactions> thirdPartyRecords = Optional.ofNullable(dataService.getThirdPartyTips(glMaintenance.getId(), processingDate))
                            .orElse(Collections.emptyList());

                    coreRecords.forEach(coreRecord -> {
                        transactionsGlMap.put(coreRecord, glMaintenance);
                        allCoreRecords.add(coreRecord);
                    });
                    thirdPartyRecords.forEach(thirdPartyRecord -> {
                        transactionsGlMap.put(thirdPartyRecord, glMaintenance);
                        allThirdPartyRecords.add(thirdPartyRecord);
                    });

                    log.info("GL {}: {} core, {} thirdparty records", glMaintenance.getGlName(), coreRecords.size(), thirdPartyRecords.size());
                }
            }

            if (allCoreRecords.isEmpty() && allThirdPartyRecords.isEmpty()) {
                return ReconciliationResult.noDataFound(moduleTypeId, processingDateStr);
            }

            log.info("Total data - Core: {}, ThirdParty: {}", allCoreRecords.size(), allThirdPartyRecords.size());
            try{
                return reconcile(moduleTypeId, gls, allCoreRecords, allThirdPartyRecords, transactionsGlMap, rules, processingDate, processingDateStr, executionTs);
            } catch (Exception e) {
                return ReconciliationResult.glReconciliationFailed(validatedGls.getFirst(), processingDateStr, "Engine failed: " + e.getMessage());
            }


        } finally {
            lockRegistry.release(lockKey);
        }

    }

    private  ReconciliationResult reconcile(Long moduleTypeId,
                                            List<GlMaintenance> gls,
                                            List<Transactions> allCoreRecords,
                                            List<Transactions> allThirdPartyRecords,
                                            Map<Transactions, GlMaintenance> transactionGlMap,
                                            List<MatchingRuleConfig> rules,
                                            Date processingDate,
                                            String processingDateStr,
                                            String executionTs) {
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow();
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
        sourceADuplicates.values().forEach(map -> map.forEach((key, indices) -> coreDuplicateIndices.put(key, new ArrayList<>(indices))));
        Map<String, List<Integer>> thirdPartyDuplicateIndices = new HashMap<>();
        sourceBDuplicates.values().forEach(map -> map.forEach((key, indices) -> thirdPartyDuplicateIndices.put(key, new ArrayList<>(indices))));
        long duplicateDetectionEndTime = System.currentTimeMillis();
        log.info("Duplicates detected in {} ms", duplicateDetectionEndTime - duplicateDetectionStartTime);

        MatchResult matchResult;
        if(hasManyToManyMatching) {
            matchResult = processManyToMany(allCoreRecords, allThirdPartyRecords, rules, transactionGlMap, coreDuplicateIndices, thirdPartyDuplicateIndices, glNumberMatchWithStatementAccount, processingDate);
        } else {
            matchResult = matchRecords(allCoreRecords, allThirdPartyRecords, rules, transactionGlMap, glNumberMatchWithStatementAccount, processingDate);
        }

        return persistResults(moduleTypeId, gls, allCoreRecords, allThirdPartyRecords, transactionGlMap, matchResult, processingDate, processingDateStr, executionTs, coreDuplicateIndices, thirdPartyDuplicateIndices);

    }

    private MatchResult processManyToMany(List<Transactions> sourceA, List<Transactions> sourceB, List<MatchingRuleConfig> rules, Map<Transactions, GlMaintenance> transactionGlMap, Map<String, List<Integer>> coreDuplicateIndices, Map<String, List<Integer>> thirdPartyDuplicateIndices, boolean glNumberMatchWithStatementAccount, Date processingDate) {
        Set<Integer> coreDuplicates = findDuplicates(coreDuplicateIndices);// Get duplicates so as to exclude them
        Set<Integer> thirdPartyDuplicates = findDuplicates(thirdPartyDuplicateIndices);
        MatchResult normalResult = matchRecords(sourceA, sourceB, rules, transactionGlMap, coreDuplicates, thirdPartyDuplicates);// perform matching without the duplicates
        Set<Integer> matchedAIndices = normalResult.sourceAToB.keySet(); // Collect the unmatched indices after matching
        Set<Integer> matchedBIndices = new HashSet<>(normalResult.sourceAToB.keySet());

        // Build maps(exceptions plus duplicates)
        Map<String, List<Transactions>> coreCombinedMap = buildRrnMap(sourceA, matchedAIndices, coreDuplicates);
        Map<String, List<Transactions>> thirdPartyCombinedMap = buildRrnMap(sourceB, matchedBIndices, thirdPartyDuplicates);

        // Find many to many matches
        MatchResult manyToManyResult = findManyToManyMatches(coreCombinedMap, thirdPartyCombinedMap, sourceA, sourceB, transactionGlMap, glNumberMatchWithStatementAccount, processingDate);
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

    private MatchResult matchRecords(List<Transactions> sourceA, List<Transactions> sourceB, List<MatchingRuleConfig> rules, Map<Transactions, GlMaintenance> transactionGlMap, boolean glNumberMatchWithStatementAccount, Date processingDate) {
        MatchResult result = new MatchResult();
        Set<Integer> matchedBIndices = new HashSet<>();


        for (MatchingRuleConfig rule : rules) {
            if (result.sourceAToB.size() == sourceA.size()) break;
            validateRuleColumns(rule);
            log.info("Applying rule [priority {}]: {}", rule.getPriority(), rule.getMatchingRuleName());

            Map<String, List<Integer>> lookupB = buildLookup(sourceB, rule, matchedBIndices);// Create a map for thirdparty transactions, use that key to look up for same in core.

            for (int ai = 0; ai < sourceA.size(); ai++) {
                if (result.sourceAToB.containsKey(ai)) continue;
                String key = buildCompositeKey(sourceA.get(ai), rule, true);
                if (key == null) continue;

                List<Integer> potentialMatches = lookupB.get(key);
                if (potentialMatches == null) continue;

                for(Integer bi : potentialMatches) {
                    if (matchedBIndices.contains(bi)) continue;

                    GlMaintenance coreGl = transactionGlMap.get(sourceA.get(ai));
                    GlMaintenance thirdPartyGl = transactionGlMap.get(sourceB.get(bi));
                    BigDecimal tolerance = rule.getTolerance() != null ? rule.getTolerance() : coreGl.getTolerance();

                    if (isWithinTolerance(sourceA.get(ai), sourceB.get(bi), rule, tolerance)) {
                        if (glNumberMatchWithStatementAccount) {
                            ReconHelperMethods.Validator validCheck = helperMethods.validator(sourceA.get(ai), sourceB.get(bi), coreGl, thirdPartyGl, true);
                            if (!validCheck.isValid()) {
                                sourceA.get(ai).setStatus("Exception");
                                sourceA.get(ai).setExceptionReason("Wrong Account Completion");
                                sourceA.get(ai).setDescription("MATCHED BUT WRONG ACCOUNT: " + validCheck.getErrorDescription());
                                sourceA.get(ai).setGlMaintenance(coreGl);
                                sourceA.get(ai).setSource("CORE");
                                sourceA.get(ai).setReconDate(processingDate);
                                sourceB.get(bi).setStatus("Exception");
                                sourceB.get(bi).setExceptionReason("Wrong Account Completion");
                                sourceB.get(bi).setDescription("MATCHED BUT WRONG ACCOUNT: " + validCheck.getErrorDescription());
                                sourceB.get(bi).setGlMaintenance(thirdPartyGl);
                                sourceB.get(bi).setSource("THIRDPARTY");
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

    private MatchResult matchRecords(List<Transactions> sourceA, List<Transactions> sourceB, List<MatchingRuleConfig> rules, Map<Transactions, GlMaintenance> transactionGlMap, Set<Integer> coreDuplicates, Set<Integer> thirdPartyDuplicates) {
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
                    GlMaintenance coreGl = transactionGlMap.get(sourceA.get(ai));
                    GlMaintenance thirdPartyGl = transactionGlMap.get(sourceB.get(bi));
                    BigDecimal tolerance = rule.getTolerance() != null ? rule.getTolerance() : coreGl.getTolerance();
                    if (isWithinTolerance(sourceA.get(ai), sourceB.get(bi), rule, tolerance)) {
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
            Long moduleTypeId,
            List<GlMaintenance> gls,
            List<Transactions> allCoreRecords,
            List<Transactions> allThirdPartyRecords,
            Map<Transactions, GlMaintenance> transactionGlMap,
            MatchResult matchResult,
            Date processingDate,
            String processingDateStr,
            String executionTs,
            Map<String, List<Integer>> coreDuplicatesIndices,
            Map<String, List<Integer>> thirdPartyDuplicatesIndices
    ) {
        long persistenceStartTime = System.currentTimeMillis();
        log.info("Persisting cross-GL reconciliation results for module: {}", moduleTypeId);
        List<MatchedPair> matchedPairs = new ArrayList<>();
        List<Transactions> transactionsToPersist = new ArrayList<>();
        List<ExceptionRecord> coreExceptions = new ArrayList<>();
        List<ExceptionRecord> thirdPartyExceptions = new ArrayList<>();
        List<ExceptionRecord> allCombinedExceptions = new ArrayList<>();

        Map<Long, GlStatistics> glStats = new HashMap<>();
        gls.forEach(gl -> glStats.put(gl.getId(), new GlStatistics()));

        int BATCH_SIZE = 10000;
        for (Map.Entry<Integer, Integer> entry : matchResult.sourceAToB.entrySet()) {
            int ai = entry.getKey();
            int bi = entry.getValue(); // get to know which Gl each core transaction and thirdparty transaction belong to
            String rule = matchResult.matchedByRule.get(ai);

            Transactions aTx = allCoreRecords.get(ai);
            Transactions bTx = allThirdPartyRecords.get(bi);
            GlMaintenance coreGl = matchResult.coreGlMap.get(ai);
            GlMaintenance thirdPartyGl = matchResult.thirdPartyGlMap.get(bi);

            buildMatchedTransaction(aTx, coreGl,"CORE", processingDate, rule);
            buildMatchedTransaction(bTx, thirdPartyGl,"THIRDPARTY", processingDate, rule);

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

        Set<Integer> matchedBIndices = new HashSet<>(matchResult.sourceAToB.values());

        for (int i = 0; i < allCoreRecords.size(); i++) {
            if (!matchResult.sourceAToB.containsKey(i)) {
                Transactions exceptionTransaction = allCoreRecords.get(i);
                GlMaintenance gl = transactionGlMap.get(exceptionTransaction);
                buildExceptionTransaction(exceptionTransaction, gl, "CORE", processingDate, "No match in Third party");

                transactionsToPersist.add(exceptionTransaction);
                ExceptionRecord coreException = ExceptionRecord.from(exceptionTransaction, "CORE", gl);
                coreExceptions.add(coreException);
                allCombinedExceptions.add(coreException);
                glStats.get(gl.getId()).incrementExceptions();

                if (transactionsToPersist.size() >= BATCH_SIZE) {
                    saveBatchTransactions(transactionsToPersist);
                    transactionsToPersist.clear();
                }
            }
        }

        for (int i = 0; i < allThirdPartyRecords.size(); i++) {
            if (!matchedBIndices.contains(i)) {
                Transactions exceptionTransaction = allThirdPartyRecords.get(i);
                GlMaintenance gl = transactionGlMap.get(exceptionTransaction);
                buildExceptionTransaction(exceptionTransaction, gl, "THIRDPARTY", processingDate, "No match in Core");

                transactionsToPersist.add(exceptionTransaction);
                ExceptionRecord exceptionRecord = ExceptionRecord.from(exceptionTransaction, "THIRDPARTY", gl);
                thirdPartyExceptions.add(exceptionRecord);
                allCombinedExceptions.add(exceptionRecord);
                glStats.get(gl.getId()).incrementExceptions();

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
        List<ReconciliationResult> individualGlResults = gls.stream()
                .map(gl -> ReconciliationResult.fromGlStatistics(gl, glStats.get(gl.getId()), processingDateStr))
                .collect(Collectors.toList());

        return ReconciliationResult.moduleSuccess(
                moduleTypeId,
                processingDateStr,
                executionTs,
                gls.size(),
                allCoreRecords.size(),
                allThirdPartyRecords.size(),
                matchResult.sourceAToB.size(),
                allCombinedExceptions.size(),
                matchedPairs,
                allCombinedExceptions,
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

    private void buildMatchedTransaction(Transactions original, GlMaintenance gl, String side, Date reconDate, String matchingRule) {
        original.setGlMaintenance(gl);
        original.setSource(side);
        original.setStatus("Match");
        original.setReconDate(reconDate);
        original.setMatchDate(new Date());
        original.setDescription(String.format("Matched via rule: %s | Original RRN: %s", matchingRule, original.getRrn()));
        original.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
    }

    private void buildExceptionTransaction(Transactions original, GlMaintenance gl, String side, Date reconDate, String reason) {
        original.setGlMaintenance(gl);
        original.setSource(side);
        original.setReconDate(reconDate);
        original.setStatus("Exception");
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

    private MatchResult findManyToManyMatches(Map<String, List<Transactions>> coreCombinedMap, Map<String, List<Transactions>> thirdPartyCombinedMap, List<Transactions> sourceA, List<Transactions> sourceB, Map<Transactions, GlMaintenance> transactionGlMap, boolean glNumberMatchWithStatementAccount, Date processingDate) {
        MatchResult matchResult = new MatchResult();

        for (String rrn : coreCombinedMap.keySet()) {
            if (thirdPartyCombinedMap.containsKey(rrn)) {
                List<Transactions> coreGroup = coreCombinedMap.get(rrn);
                List<Transactions> thirdPartyGroup = thirdPartyCombinedMap.get(rrn);
                if (groupAmountsMatch(coreGroup, thirdPartyGroup)) {
                    markAsMatched(coreGroup, thirdPartyGroup, sourceA, sourceB, transactionGlMap, matchResult, glNumberMatchWithStatementAccount, processingDate);
                }
            }
        }
        return matchResult;
    }

    private boolean groupAmountsMatch(List<Transactions> coreGroup, List<Transactions> thirdPartyGroup) {
        BigDecimal coreTotal = coreGroup
                .stream()
                .map(Transactions::getTranAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal thirdPartyTotal = thirdPartyGroup
                .stream()
                .map(Transactions::getTranAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tolerance = BigDecimal.valueOf(0.1);
        BigDecimal difference = coreTotal.subtract(thirdPartyTotal).abs();
        return difference.compareTo(tolerance) <= 0;
    }

    private void markAsMatched(List<Transactions> coreGroup, List<Transactions> thirdPartyGroup, List<Transactions> sourceA, List<Transactions> sourceB, Map<Transactions, GlMaintenance> transactionGlMap, MatchResult matchResult, boolean glNumberMatchWithStatementAccount, Date processingDate) {
        int minSize = Math.min(coreGroup.size(), thirdPartyGroup.size());
        for (int i = 0; i < minSize; i++) {
            Transactions coreTransaction = coreGroup.get(i);
            Transactions thirdPartyTransaction = thirdPartyGroup.get(i);
            GlMaintenance coreGlMaintenance = transactionGlMap.get(coreTransaction);
            GlMaintenance thirdPartyGlMaintenance = transactionGlMap.get(thirdPartyTransaction);
            int ai = sourceA.indexOf(coreTransaction);
            int bi = sourceB.indexOf(thirdPartyTransaction);

            if (ai != -1 && bi != -1) continue;
            if(glNumberMatchWithStatementAccount) {
                ReconHelperMethods.Validator validator = helperMethods.validator(coreTransaction, thirdPartyTransaction, coreGlMaintenance, thirdPartyGlMaintenance, true);
                if (!validator.isValid()) {
                    helperMethods.markUnmatched(coreTransaction, coreGlMaintenance, "CORE", processingDate, validator.getErrorDescription());
                    helperMethods.markUnmatched(thirdPartyTransaction, thirdPartyGlMaintenance, "THIRDPARTY", processingDate, validator.getErrorDescription());
                    continue;
                }
            }
                matchResult.sourceAToB.put(ai, bi);
                matchResult.matchedByRule.put(ai, "MANY_TO_MANY_RRN_MATCH");
                matchResult.coreGlMap.put(ai, transactionGlMap.get(coreTransaction));
                matchResult.thirdPartyGlMap.put(bi, transactionGlMap.get(thirdPartyTransaction));

        }

    }

    private MatchResult combineMatchResults(MatchResult matchResult1, MatchResult matchResult2) {
        MatchResult combined = new MatchResult();
        combined.sourceAToB.putAll(matchResult1.sourceAToB);
        combined.matchedByRule.putAll(matchResult1.matchedByRule);
        combined.thirdPartyGlMap.putAll(matchResult1.thirdPartyGlMap);
        combined.coreGlMap.putAll(matchResult1.coreGlMap);
        combined.sourceAToB.putAll(matchResult2.sourceAToB);
        combined.matchedByRule.putAll(matchResult2.matchedByRule);
        combined.thirdPartyGlMap.putAll(matchResult2.thirdPartyGlMap);
        combined.coreGlMap.putAll(matchResult2.coreGlMap);
        return combined;
    }

}