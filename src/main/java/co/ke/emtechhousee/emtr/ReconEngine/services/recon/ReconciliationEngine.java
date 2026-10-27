package co.ke.emtechhousee.emtr.ReconEngine.services.recon;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.services.BalanceMatcher;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.PendingRecon;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionPreferenceRequestDTO;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.UnmatchedTotals;
import co.ke.emtechhousee.emtr.ReconEngine.enums.PreConditionAction;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.DateInterceptor;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.PendingReconStore;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconSuccess;
import co.ke.emtechhousee.emtr.ReconEngine.models.TransactionPreference;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.PreprocessingConfigurationsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionPrefrenceRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.containslogic.PairFinder;
import co.ke.emtechhousee.emtr.ReconEngine.services.variancelogic.VarianceTracking;
import co.ke.emtechhousee.emtr.ReconEngine.services.containslogic.Grams;
import co.ke.emtechhousee.emtr.ReconEngine.utils.BatchPersister;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.components.BoundaryHandler;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.DuplicateKeysIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.services.ConditionEvaluator;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service.ReconStatusService;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.FloatRecon.service.FloatReconService;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.ProcessingStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Services.GlobalRollbackRequestService;
import co.ke.emtechhousee.emtr.ReconEngine.services.scanner.FileScanPreprocessor;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.VarianceCheck.Service.VarianceCalculationService;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidConfigException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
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
    private final ReconProgressTracker reconProgressTracker;
    private final ReconHelperMethods helperMethods;
    private final MatchingConfigRepository matchingConfigRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final AuditTrailProvider audit;
    private final ReconStatusService reconStatusService;
    private final ReconMgtService reconMgtService;
    private final VarianceTracking varianceTracking;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final TransactionPrefrenceRepository transactionPrefenceRepository;
    private final PreprocessingConfigurationsRepository preprocessingConfigurationsRepository;
    private final ModuleSessionRepository moduleSessionRepository;
    private final ConditionEvaluator conditionEvaluator;
    private final BatchPersister batchPersister;
    private final BoundaryHandler boundaryHandler;
    private final FloatReconService floatReconService;
    private final VarianceCalculationService varianceCalculationService;
    private final GlobalRollbackRequestService globalRollbackRequestService;
    private final BalanceMatcher balanceMatcher;
    @PersistenceContext
    private EntityManager entityManager;
    private final CreditService creditService;
    private final Grams grams = new Grams(this::getFieldValue, this::getStringForTPI, this::safeLower, this::ngrams3, this::containsLogic);
    private final FileScanPreprocessor fileScanPreprocessor;
    private final DateInterceptor dateInterceptor;
    private final PendingReconStore pendingReconStore;
    private static final long TIMEOUT = 30;
    private final ScheduledExecutorService dateDecisionScheduler = Executors.newSingleThreadScheduledExecutor();
    private final Map<Long, ScheduledFuture<?>> pendingAutoCancels = new ConcurrentHashMap<>();

    public ResponseEntity<EntityResponse<?>> executeReconciliation(Long moduleTypeId, String processingDateStr, Long sessionId, boolean proceedOnFileMiss, boolean proceedOnDateMismatch) throws Exception {
        Instant executionStartTime = Instant.now();
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow();
        var pendingrollback=globalRollbackRequestService.getRequestByModuleTypeAndStatus(moduleType, ProcessingStatus.PENDING);
        var inprogressRollBack=globalRollbackRequestService.getRequestByModuleTypeAndStatus(moduleType, ProcessingStatus.IN_PROGRESS);

        if(pendingrollback.isPresent()){
            log.warn("pending roll back {}",pendingrollback);
            throw new InvalidConfigException("There is a pending Roll Back Request Awaiting Approval");
        }

        if(inprogressRollBack.isPresent()){
            log.warn("There is an in progress Roll back in Place {}",inprogressRollBack);
            throw new InvalidConfigException("There is an in progress Roll back in Place ");
        }

            if (!moduleType.getStatus().equals(Boolean.TRUE)) {
            throw new ResourceValidationException("Activate reconciliation for this module first");
        }


        Date reconDate = helperMethods.parseReconDate(processingDateStr);
        if (moduleType.getReconType() == ReconType.FLOAT) {
            return floatReconService.executeFloatRecon(moduleType, processingDateStr, reconDate, sessionId);
        }

        ModuleSession session = helperMethods.resolveAndValidateSession(moduleType, sessionId, moduleSessionRepository);
        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId);
        boolean hasBridgeFile = moduleType.getHasBridgeFile();
        List<GlMaintenance> validatedGls = new ArrayList<>();
        Date processingDate = null;
        boolean success = false;
        boolean paused = false;
        List<Transactions> allCoreRecords = new ArrayList<>();
        List<Transactions> allThirdPartyRecords = new ArrayList<>();

        try (var ignored = lockRegistry.acquire(lockKey)) {
            reconProgressTracker.start(moduleTypeId);
            reconMgtService.saveReconMgtDetails(moduleType, moduleType.getGlMaintenances(), reconDate, executionStartTime, executionStartTime, ModuleType.ProcessType.RECONCILIATION, ReconMgtStatus.IN_PROGRESS, session);
            EntityResponse<?> preConditionCheck = helperMethods.validatePreconditions(reconDate, moduleType, session, PreConditionAction.RECON);
            if (preConditionCheck != null) {
                audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("module", moduleType.getModuleName(), "date", processingDateStr, "reason", preConditionCheck.getMessage()),
                        "Reconciliation pre-condition check failed: " + preConditionCheck.getMessage());
                reconProgressTracker.fail(moduleTypeId, preConditionCheck.getMessage());
                return ResponseEntity.status(preConditionCheck.getStatusCode()).body(preConditionCheck);
            }

            log.info("Reconciliation started for module={}, date={}", moduleTypeId, reconDate);
            processingDate = helperMethods.parseReconDate(processingDateStr);
            lockRegistry.updateActivity(lockKey);

            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
            if (gls.isEmpty()) {
                audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("module", moduleType.getModuleName(), "date", processingDateStr),
                        "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail() + ": No active gls configured under this module");
                throw new ResourceNotFoundException("No active gls configured under this module");
            }
            log.info("Found {} GLs under this module: {}", gls.size(), gls.stream().map(GlMaintenance::getGlName).collect(Collectors.toList()));

            Optional<MatchingConfig> matchingConfigOpt = matchingConfigRepository.findById(moduleTypeId);

            if (matchingConfigOpt.isEmpty() && moduleType.getReconType() != ReconType.FLOAT) {
                audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("module", moduleType.getModuleName(), "date", processingDateStr),
                        "No matching configurations associated to this module");
                throw new ResourceNotFoundException("No matching configurations associated to this module");
            }

            MatchingConfig matchingConfig = matchingConfigOpt.get();
            ValidationOutcome validationOutcome = checkEngineConfigs(matchingConfig);

            List<TransactionPairIdentifier> tpis = validationOutcome.activeTpis;
            List<MatchingRuleConfig> mrcs = validationOutcome.activeMrcs;
            DuplicateKeysIdentifier dupConfig = validationOutcome.dupConfig;

            log.info("Found {} GLs, {} TPIs and {} MRCs for module", gls.size(), tpis.size(), mrcs.size());

            for (GlMaintenance gl : gls) {
                GlMaintenance validatedGl = validateAndLoadGl(gl.getId(), moduleType);
                if (validatedGl == null) {
                    audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.INITIATE, AuditEventStatus.FAILED,
                            Map.of("module", moduleType.getModuleName(), "gl", gl.getGlName()),
                            "GL not eligible for RECON");
                    throw new ResourceValidationException("One or more gls are not eligible for RECON");
                }
                validatedGls.add(validatedGl);
            }

            List<Transactions> bridgedRecords = new ArrayList<>();
            List<GLBalance> allGlBalances = new ArrayList<>();

            boolean isCoreCombined = Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles());
            boolean isThirdPartyCombined = Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles());

            reconProgressTracker.update(moduleTypeId, "Loading files", 15);


            if (Boolean.TRUE.equals(moduleType.getScanCoreFiles())) {
                reconProgressTracker.update(moduleTypeId, "Scanning files for duplicates", 20);
                try {
                    fileScanPreprocessor.preprocessIfEnabled(moduleType, processingDateStr, session);
                } catch (Exception scanEx) {
                    log.error("scanFile: scan stage threw unexpectedly for module={} date={} " +
                              "— continuing with original files",
                              moduleType.getModuleName(), processingDateStr, scanEx);
                }
            } else {
                log.debug("scanFile: disabled on module={} — skipping scan stage",
                          moduleType.getModuleName());
            }

            helperMethods.getRecords(validatedGls, processingDateStr, processingDate, allCoreRecords, allThirdPartyRecords, bridgedRecords, isCoreCombined, isThirdPartyCombined, hasBridgeFile, moduleType, session, proceedOnFileMiss, allGlBalances);
            lockRegistry.updateActivity(lockKey);
            reconProgressTracker.update(moduleTypeId, "Preparing records", 45);


            List<String> coreDup = (dupConfig != null && Boolean.TRUE.equals(dupConfig.getStatus()))
                    ? new ArrayList<>(dupConfig.getSourceColumns()) : List.of();
            List<String> thirdPartyDup = (dupConfig != null && Boolean.TRUE.equals(dupConfig.getStatus()))
                    ? new ArrayList<>(dupConfig.getDestinationColumns()) : List.of();

            PendingRecon loaded = new PendingRecon(moduleType, gls, validatedGls, tpis, mrcs, coreDup, thirdPartyDup, processingDateStr, processingDate, sessionId,
                    session, hasBridgeFile, allCoreRecords, allThirdPartyRecords, bridgedRecords, allGlBalances, executionStartTime);
            boolean coreMismatch = dateInterceptor.verify(moduleType, allCoreRecords, reconDate);
            boolean tpMismatch = dateInterceptor.verify(moduleType, allThirdPartyRecords, reconDate);

            if (!proceedOnDateMismatch && (coreMismatch || tpMismatch)) {
                paused = true;
                pendingReconStore.put(moduleTypeId, loaded);
                reconProgressTracker.awaitingDateDecision(moduleTypeId);
                return ResponseEntity.accepted().body(buildDateMismatchResponse(moduleTypeId).getBody());
            }

            EntityResponse<Object> response = runPhase(loaded);
            success = true;
            reconProgressTracker.complete(moduleTypeId, response.getMessage());

            EntityResponse<?> body = response;
            return ResponseEntity.ok(body);

        } catch (Exception e) {
            log.error("Reconciliation failed for module={}, date={}", moduleTypeId, processingDateStr, e);
            reconProgressTracker.fail(moduleTypeId, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.COMPLETE, AuditEventStatus.FAILED,
                    Map.of(
                            "module", moduleType.getModuleName(),
                            "date", processingDateStr,
                            "error", e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()
                    ),
                    "Reconciliation failed for module " + moduleType.getModuleName() + ": " + e.getMessage());
            throw e;
        } finally {
            if (!paused) {
                if (!success && Objects.equals(moduleType.getReconType(), ReconType.PESALINK)
                        && session != null && processingDate != null) {
                    boundaryHandler.pushReconFailed(
                            moduleType.getId(), session.getId(), processingDateStr,
                            "Reconciliation failed");
                }
                Map<Long, Map<String, ReconMgtService.StatusAggregate>> glStatusCounts = computeGlStatusCounts(allCoreRecords, allThirdPartyRecords);
                persistFinalReconMgtStatus(moduleType, validatedGls, reconDate, executionStartTime,
                        success ? ReconMgtStatus.COMPLETED : ReconMgtStatus.FAILED, session, glStatusCounts);
                varianceTracking.cleanUp();
                creditService.cleanUp();
            }
        }
    }


    @Transactional
    public ResponseEntity<EntityResponse<?>> resumeReconciliation(Long moduleTypeId, boolean proceed) {
        cancelScheduledAutoCancel(moduleTypeId);

        PendingRecon pending = pendingReconStore.take(moduleTypeId);
        if (pending == null) {
            throw new ResourceNotFoundException("No reconciliation is currently awaiting a date-mismatch decision for module: " + moduleTypeId);
        }

        pending = reattach(pending);

        if (!proceed) {
            return cancelPending(pending, "Reconciliation cancelled — core transaction dates did not match the recon date.");
        }

        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId);
        boolean success = false;

        try (var ignored = lockRegistry.acquire(lockKey)) {
            reconProgressTracker.update(moduleTypeId, "Resuming reconciliation after date confirmation", 48);

            EntityResponse<Object> successResponse = runPhase(pending);
            success = true;
            reconProgressTracker.complete(moduleTypeId, successResponse.getMessage());

            EntityResponse<?> body = successResponse;
            return ResponseEntity.ok(body);

        } catch (Exception e) {
            log.error("Reconciliation failed after resuming from date-mismatch decision for module={}, date={}",
                    moduleTypeId, pending.processingDateStr(), e);
            reconProgressTracker.fail(moduleTypeId, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.COMPLETE, AuditEventStatus.FAILED,
                    Map.of(
                            "module", pending.moduleType().getModuleName(),
                            "date", pending.processingDateStr(),
                            "error", e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()
                    ),
                    "Reconciliation failed for module " + pending.moduleType().getModuleName() + ": " + e.getMessage());
            throw new RuntimeException(e);
        } finally {
            if (!success && Objects.equals(pending.moduleType().getReconType(), ReconType.PESALINK) && pending.session() != null) {
                boundaryHandler.pushReconFailed(pending.moduleType().getId(), pending.session().getId(), pending.processingDateStr(), "Reconciliation failed");
            }
            Map<Long, Map<String, ReconMgtService.StatusAggregate>> glStatusCounts =
                    computeGlStatusCounts(pending.allCoreRecords(), pending.allThirdPartyRecords());
            persistFinalReconMgtStatus(pending.moduleType(), pending.validatedGls(), pending.processingDate(),
                    pending.executionStartTime(), success ? ReconMgtStatus.COMPLETED : ReconMgtStatus.FAILED,
                    pending.session(), glStatusCounts);
            varianceTracking.cleanUp();
            creditService.cleanUp();
        }
    }

    private ResponseEntity<EntityResponse<?>> cancelPending(PendingRecon pending, String message) {
        reconProgressTracker.fail(pending.moduleType().getId(), message);
        reconMgtService.saveReconMgtDetails(pending.moduleType(), pending.validatedGls(), pending.processingDate(),
                pending.executionStartTime(), Instant.now(), ModuleType.ProcessType.RECONCILIATION,
                ReconMgtStatus.FAILED, pending.session());
        varianceTracking.cleanUp();
        creditService.cleanUp();

        EntityResponse<Object> cancelledResponse = new EntityResponse<>();
        cancelledResponse.setMessage(message);
        cancelledResponse.setStatusCode(200);
        cancelledResponse.setReconStatus(false);

        EntityResponse<?> body = cancelledResponse;
        return ResponseEntity.ok(body);
    }

    private PendingRecon reattach(PendingRecon p) {
        ModuleType moduleType = entityManager.merge(p.moduleType());
        List<GlMaintenance> gls = p.gls().stream()
                .map(entityManager::merge)
                .collect(Collectors.toList());
        List<GlMaintenance> validatedGls = p.validatedGls().stream()
                .map(entityManager::merge)
                .collect(Collectors.toList());
        List<TransactionPairIdentifier> tpis = p.tpis().stream()
                .map(entityManager::merge)
                .collect(Collectors.toList());
        List<MatchingRuleConfig> mrcs = p.mrcs().stream()
                .map(entityManager::merge)
                .collect(Collectors.toList());
        ModuleSession session = p.session() != null ? entityManager.merge(p.session()) : null;

        return new PendingRecon(
                moduleType, gls, validatedGls, tpis, mrcs,
                p.coreDup(), p.thirdPartyDup(),
                p.processingDateStr(), p.processingDate(), p.sessionId(),
                session, p.hasBridgeFile(),
                p.allCoreRecords(), p.allThirdPartyRecords(), p.bridgedRecords(),
                p.allGlBalances(), p.executionStartTime()
        );
    }

    private EntityResponse<Object> runPhase(PendingRecon pending) {
        ModuleType moduleType = pending.moduleType();
        List<GlMaintenance> gls = pending.gls();
        List<Transactions> allCoreRecords = pending.allCoreRecords();
        List<Transactions> allThirdPartyRecords = pending.allThirdPartyRecords();
        List<Transactions> bridgedRecords = pending.bridgedRecords();
        List<GLBalance> allGlBalances = pending.allGlBalances();
        Date processingDate = pending.processingDate();
        String processingDateStr = pending.processingDateStr();
        ModuleSession session = pending.session();
        List<TransactionPairIdentifier> tpis = pending.tpis();
        List<MatchingRuleConfig> mrcs = pending.mrcs();
        Long moduleTypeId = moduleType.getId();

        if (Objects.equals(moduleType.getReconType(), ReconType.PESALINK) && session != null) {
            if (!allThirdPartyRecords.isEmpty()) {
                allThirdPartyRecords.clear();
            }
            log.info("PESALINK: Core records count (Outstanding + New Sliced): {}", allCoreRecords.size());
        }

        allCoreRecords.forEach(this::normalizeAmount);
        allThirdPartyRecords.forEach(this::normalizeAmount);

        allCoreRecords.sort(Comparator.comparing(Transactions::getTranAmount).reversed());
        allThirdPartyRecords.sort(Comparator.comparing(Transactions::getTranAmount).reversed());
        reconProgressTracker.update(moduleTypeId, "Normalizing records", 48);

        if (allCoreRecords.isEmpty() && allThirdPartyRecords.isEmpty()) {
            audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.COMPLETE, AuditEventStatus.SUCCESS,
                    Map.of("module", moduleType.getModuleName(), "date", processingDateStr),
                    "No data found for Reconciliation — recorded as a 0-record completed run for module: " + moduleType.getModuleName());

            String sessionLabel = session != null ? " | Session: " + session.getSessionName() : "";
            String zeroRecordsMessage = "Reconciliation completed successfully for date: " + processingDate + sessionLabel + " (0 records found)";

            EntityResponse<Object> zeroRecordsResponse = new EntityResponse<>();
            zeroRecordsResponse.setMessage(zeroRecordsMessage);
            zeroRecordsResponse.setStatusCode(200);
            zeroRecordsResponse.setReconStatus(true);
            return zeroRecordsResponse;
        }

        List<Transactions> chargesCore = new ArrayList<>();
        List<Transactions> chargesThirdParty = new ArrayList<>();

        allCoreRecords.removeIf(txn -> {
            boolean excludeFromRecon = Boolean.TRUE.equals(txn.getIsExcludedInRecon());
            if (excludeFromRecon) chargesCore.add(txn);
            return excludeFromRecon;
        });

        allThirdPartyRecords.removeIf(txn -> {
            boolean excludeFromRecon = Boolean.TRUE.equals(txn.getIsExcludedInRecon());
            if (excludeFromRecon) chargesThirdParty.add(txn);
            return excludeFromRecon;
        });

        boolean isControlledGl = preprocessingConfigurationsRepository.existsByModuleType_IdAndActiveTrueAndIsControlledGlTrue(moduleTypeId);
        if (isControlledGl && Boolean.TRUE.equals(moduleType.getAutoBalanceMatching())) {
            throw new InvalidConfigException("For Auto balance matching, system requires third party data.");
        }
        boolean autoCleanDuplicates = Boolean.TRUE.equals(moduleType.getAutoCleanDuplicates());

        if (isControlledGl) {
            List<Transactions> allRecords = new ArrayList<>(allCoreRecords.size() + allThirdPartyRecords.size());
            allRecords.addAll(allCoreRecords);
            allRecords.addAll(allThirdPartyRecords);

            List<Transactions> credits = allRecords.stream()
                    .filter(txn -> CONSTANTS.Credit.equalsIgnoreCase(txn.getTranType()))
                    .toList();
            List<Transactions> debits = allRecords.stream()
                    .filter(txn -> CONSTANTS.Debit.equalsIgnoreCase(txn.getTranType()))
                    .toList();

            allCoreRecords.clear();
            allCoreRecords.addAll(credits);
            allThirdPartyRecords.clear();
            allThirdPartyRecords.addAll(debits);

            log.info("Controlled GL mode enabled: Credits={}, Debits={}", allCoreRecords.size(), allThirdPartyRecords.size());
        }
        reconProgressTracker.update(moduleTypeId, "Filtering charge transactions", 51);

        log.info(".........................................................................");

        int coreSize = allCoreRecords.size();
        int tpSize = allThirdPartyRecords.size();
        String createdBy = subsidiaryConfigImpl.getFullNameOrEmail();
        Map<String, Transactions> uniqueCore = new ConcurrentHashMap<>((int) (coreSize * 0.75f + 1));
        Map<String, Transactions> uniqueThirdParty = new ConcurrentHashMap<>((int) (tpSize * 0.75f + 1));
        List<Transactions> coreDuplicates;
        List<Transactions> thirdPartyDuplicates;

        List<String> coreColumns = pending.coreDup();
        List<String> tpColumns = pending.thirdPartyDup();

        final Function<Transactions, String> coreKeyFn = coreColumns.isEmpty() ? null :
                txn -> {
                    var sb = new StringBuilder(96);
                    boolean first = true;
                    boolean atLeastOneNonNull = false;
                    for (String col : coreColumns) {
                        Object val = getFieldValue(txn, col);
                        if (val != null && !val.toString().trim().isEmpty()) {
                            atLeastOneNonNull = true;
                        }
                        String s = (val == null) ? "" : val.toString().trim().toUpperCase();
                        if (!first) sb.append('\u001E');
                        sb.append(s);
                        first = false;
                    }
                    if (!atLeastOneNonNull) {
                        throw new ResourceValidationException("Kindly make sure you configured all required columns for reconciliation. For undefined RRNs please provide a fallback field or value ");
                    }
                    return sb.isEmpty() ? null : sb.toString();
                };

        final Function<Transactions, String> tpKeyFn = tpColumns.isEmpty() ? null :
                txn -> {
                    var sb = new StringBuilder(96);
                    boolean first = true;
                    boolean atLeastOneNonNull = false;
                    for (String col : tpColumns) {
                        Object val = getFieldValue(txn, col);
                        if (val != null && !val.toString().trim().isEmpty()) {
                            atLeastOneNonNull = true;
                        }
                        String s = (val == null) ? "" : val.toString().trim().toUpperCase();
                        if (!first) sb.append('\u001E');
                        sb.append(s);
                        first = false;
                    }
                    if (!atLeastOneNonNull) {
                        log.error("Transaction with all null/empty key columns detected. Columns configured: {}", tpColumns);
                        throw new ResourceValidationException("Kindly make sure you configured all required columns for reconciliation. For undefined RRNs please provide a fallback field or value ");
                    }
                    return sb.isEmpty() ? null : sb.toString();
                };

        Map<String, List<Transactions>> coreGroups = new HashMap<>((int) (coreSize * 0.6f + 1), 0.9f);
        if (coreKeyFn != null) {
            Date finalProcessingDate1 = processingDate;
            Long finalSessionId1 = pending.sessionId();
            coreGroups = allCoreRecords.parallelStream()
                    .peek(txn -> {
                        if (txn.getStatus() == null) {
                            txn.setStatus(CONSTANTS.PENDING);
                        }
                        if (!isControlledGl) {
                            txn.setSource(SourceType.SOURCE);
                        }
                        if (txn.getReconDate() == null) {
                            txn.setReconDate(finalProcessingDate1);
                        }
                        txn.setLastCheckedDate(finalProcessingDate1);
                        if (finalSessionId1 != null) {
                            txn.setLastCheckedSessionId(finalSessionId1);
                        }
                        txn.setCreatedBy(createdBy);
                    })
                    .filter(txn -> coreKeyFn.apply(txn) != null)
                    .collect(Collectors.groupingByConcurrent(coreKeyFn, ConcurrentHashMap::new, Collectors.toList()));
        }

        if (autoCleanDuplicates) {
            coreDuplicates = new ArrayList<>();
            coreGroups.values().parallelStream().forEach(group -> {
                Transactions t = group.getFirst();
                assert coreKeyFn != null;
                String dupKey = coreKeyFn.apply(t);
                if (dupKey != null) uniqueCore.put(dupKey, t);
            });
        } else {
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
                        if (dupKey != null) uniqueCore.put(dupKey, t);
                    });
        }
        reconProgressTracker.update(moduleTypeId, "Deduplicating core records", 55);

        Map<String, List<Transactions>> tpGroups = new HashMap<>((int) (tpSize * 0.6f + 1), 0.9f);
        if (tpKeyFn != null) {
            Date finalProcessingDate = processingDate;
            Long finalSessionId2 = pending.sessionId();
            tpGroups = allThirdPartyRecords.parallelStream()
                    .peek(txn -> {
                        if (txn.getStatus() == null) {
                            txn.setStatus(CONSTANTS.PENDING);
                        }
                        if (!isControlledGl) {
                            txn.setSource(SourceType.DESTINATION);
                        }
                        if (txn.getReconDate() == null) {
                            txn.setReconDate(finalProcessingDate);
                        }
                        txn.setLastCheckedDate(finalProcessingDate);
                        if (finalSessionId2 != null) {
                            txn.setLastCheckedSessionId(finalSessionId2);
                        }
                        txn.setCreatedBy(createdBy);
                    })
                    .filter(txn -> tpKeyFn.apply(txn) != null)
                    .collect(Collectors.groupingByConcurrent(tpKeyFn, ConcurrentHashMap::new, Collectors.toList()));
        }

        if (autoCleanDuplicates) {
            thirdPartyDuplicates = new ArrayList<>();
            tpGroups.values().parallelStream().forEach(group -> {
                Transactions t = group.getFirst();
                assert tpKeyFn != null;
                String dupKey = tpKeyFn.apply(t);
                if (dupKey != null) uniqueThirdParty.put(dupKey, t);
            });
        } else {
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
                        if (dupKey != null) uniqueThirdParty.put(dupKey, t);
                    });
        }
        reconProgressTracker.update(moduleTypeId, "Deduplicating third-party records", 59);

        log.info("Total data - Core: {}, ThirdParty: {}", coreSize, tpSize);
        log.info("Unique - Core: {}, ThirdParty: {}", uniqueCore.size(), uniqueThirdParty.size());
        log.info("Duplicates - Core: {}, ThirdParty: {}", coreDuplicates.size(), thirdPartyDuplicates.size());

        if (uniqueCore.isEmpty() && uniqueThirdParty.isEmpty() && coreDuplicates.isEmpty() && thirdPartyDuplicates.isEmpty()) {
            audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("module", moduleType.getModuleName(), "date", processingDateStr),
                    "No valid records found for Reconciliation after duplicate separation");
            throw new ResourceNotFoundException("No valid records found for Reconciliation after duplicate separation");
        }

        reconProgressTracker.update(moduleTypeId, "Matching and classifying transactions", 60);
        reconcile(moduleType, gls, uniqueCore, uniqueThirdParty, coreDuplicates, thirdPartyDuplicates, tpis, mrcs, processingDate, coreKeyFn, tpKeyFn, chargesCore, chargesThirdParty, bridgedRecords, session, allGlBalances);
        reconProgressTracker.update(moduleTypeId, "Finalizing", 90);

        String sessionLabel = session != null ? " | Session: " + session.getSessionName() : "";
        String successMessage = "Reconciliation completed successfully for date: " + processingDate + sessionLabel;

        audit.log(SYSTEM_MODULES.RECON_ENGINE, AuditEventType.COMPLETE, AuditEventStatus.SUCCESS,
                Map.of(
                        "module", moduleType.getModuleName(),
                        "date", processingDateStr,
                        "coreRecords", coreSize,
                        "thirdPartyRecords", tpSize,
                        "uniqueCore", uniqueCore.size(),
                        "uniqueThirdParty", uniqueThirdParty.size(),
                        "coreDuplicates", coreDuplicates.size(),
                        "thirdPartyDuplicates", thirdPartyDuplicates.size(),
                        "durationMs", Instant.now().toEpochMilli() - pending.executionStartTime().toEpochMilli()
                ),
                "Reconciliation completed successfully for module: " + moduleType.getModuleName());

        EntityResponse<Object> successResponse = new EntityResponse<>();
        successResponse.setMessage(successMessage);
        successResponse.setStatusCode(200);
        successResponse.setReconStatus(true);
        return successResponse;
    }

    // Final status write out of the executeReconciliation finally block — if this throws
    // (e.g. a broken DB connection pool, the same condition that can trigger the FAILED
    // status in the first place) the ReconMgt row is left stuck at IN_PROGRESS forever with
    // no further error surfaced. Retry a couple of times, since a retry gets a fresh
    // connection from the pool and is very likely to succeed even if the original one died.
    private void persistFinalReconMgtStatus(ModuleType moduleType, List<GlMaintenance> validatedGls, Date reconDate,
                                             Instant executionStartTime, ReconMgtStatus status, ModuleSession session,
                                             Map<Long, Map<String, ReconMgtService.StatusAggregate>> glStatusCounts) {
        final int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                reconMgtService.saveReconMgtDetails(moduleType, validatedGls, reconDate, executionStartTime, Instant.now(),
                        ModuleType.ProcessType.RECONCILIATION, status, session, glStatusCounts);
                return;
            } catch (Exception e) {
                if (attempt >= maxAttempts) {
                    log.error("Failed to persist final ReconMgt status={} for module={}, date={} after {} attempts — " +
                                    "this reconciliation may be stuck as IN_PROGRESS and require manual correction",
                            status, moduleType.getId(), reconDate, attempt, e);
                    return;
                }
                log.warn("Attempt {} to persist final ReconMgt status={} for module={}, date={} failed, retrying",
                        attempt, status, moduleType.getId(), reconDate, e);
                try {
                    Thread.sleep(300L * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private Map<Long, Map<String, ReconMgtService.StatusAggregate>> computeGlStatusCounts(List<Transactions> allCoreRecords, List<Transactions> allThirdPartyRecords) {
        Map<Long, Map<String, long[]>> countsByGlId = new HashMap<>();
        Map<Long, Map<String, BigDecimal>> amountsByGlId = new HashMap<>();
        for (List<Transactions> records : List.of(allCoreRecords, allThirdPartyRecords)) {
            if (records == null) continue;
            for (Transactions tx : records) {
                if (tx.getGlMaintenance() == null) continue;
                Long glId = tx.getGlMaintenance().getId();
                String statusName = tx.getStatus() != null ? tx.getStatus() : "Unknown";
                countsByGlId.computeIfAbsent(glId, k -> new LinkedHashMap<>())
                        .computeIfAbsent(statusName, k -> new long[1])[0]++;
                BigDecimal amount = tx.getTranAmount() != null ? tx.getTranAmount() : BigDecimal.ZERO;
                amountsByGlId.computeIfAbsent(glId, k -> new LinkedHashMap<>())
                        .merge(statusName, amount, BigDecimal::add);
            }
        }

        Map<Long, Map<String, ReconMgtService.StatusAggregate>> result = new HashMap<>();
        countsByGlId.forEach((glId, statusCounts) -> {
            Map<String, ReconMgtService.StatusAggregate> perStatus = new LinkedHashMap<>();
            Map<String, BigDecimal> statusAmounts = amountsByGlId.getOrDefault(glId, Collections.emptyMap());
            statusCounts.forEach((statusName, count) -> perStatus.put(statusName,
                    new ReconMgtService.StatusAggregate(count[0], statusAmounts.getOrDefault(statusName, BigDecimal.ZERO))));
            result.put(glId, perStatus);
        });
        return result;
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
            throw new InvalidConfigException("System cannot separate duplicates from unique transactions, please configure one identifier");
        }

        return new ValidationOutcome(activeTpis, activeMrcs, dupConfig);
    }


    private void reconcile(ModuleType moduleType, List<GlMaintenance> gls, Map<String, Transactions> uniqueCoreTransactions, Map<String, Transactions> uniqueThirdPartyTransactions, List<Transactions> coreDuplicates, List<Transactions> thirdPartyDuplicates, List<TransactionPairIdentifier> tpis, List<MatchingRuleConfig> rules, Date processingDate, Function<Transactions, String> coreKeyFn, Function<Transactions, String> tpKeyFn, List<Transactions> chargesCore, List<Transactions> chargesThirdParty, List<Transactions> bridgeRecords, ModuleSession session, List<GLBalance> allGlBalances) {

        Long sessionId = (session != null) ? session.getId() : null;

        for (GlMaintenance gl : gls) {
            varianceTracking.trackPerGl(gl);
        }

        boolean hasManyToManyMatching = Boolean.TRUE.equals(moduleType.getHasManyToManyMatching());
        boolean glNumberMatchWithStatementAccount = Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount());
        boolean isStreamEnabled = preprocessingConfigurationsRepository.existsByModuleType_IdAndActiveTrueAndEngageValueStreamingTrue(moduleType.getId());
        boolean isMultiPairerResolution = preprocessingConfigurationsRepository.existsByModuleType_IdAndActiveTrueAndEngageMultiPairerResolutionTrue(moduleType.getId());
        boolean applyVarianceCheck = Boolean.TRUE.equals(moduleType.getPostVarianceCheck());
        boolean autoBalanceMatching = Boolean.TRUE.equals(moduleType.getAutoBalanceMatching());
        boolean creditAmortizationEnabled = Boolean.TRUE.equals(moduleType.getCreditAmortizationEnabled());

        MatchResult matchResult;
        List<Transactions> unmatchedCore = new ArrayList<>();
        List<Transactions> unmatchedThirdParty = new ArrayList<>();
        Map<String, Transactions> allCoreTransactionsByDupKey = null;
        Map<String, Transactions> allThirdPartyTransactionsByDupKey = null;
        Map<String, Map<String, Transactions>> autoBalanceCoreGroups = null;
        Map<String, Map<String, Transactions>> autoBalanceThirdPartyGroups = null;

        if (autoBalanceMatching) {
            if (tpis.size() > 1) {
                throw new InvalidConfigException(
                        "AutoBalanceMatching requires exactly one TPI to be configured, but found " + tpis.size() +
                                ". Please deactivate all but one TPI for this module.");
            }
            TransactionPairIdentifier autoBalanceTpi = tpis.getFirst();

            Map<String, Map<String, Transactions>> coreRrnGroups = buildAllRrnGroupMap(uniqueCoreTransactions, coreDuplicates, autoBalanceTpi, true);
            Map<String, Map<String, Transactions>> thirdPartyRrnGroups = buildAllRrnGroupMap(uniqueThirdPartyTransactions, thirdPartyDuplicates, autoBalanceTpi, false);

            log.info("AutoBalanceMatching: core groups={}, thirdParty groups={}", coreRrnGroups.size(), thirdPartyRrnGroups.size());

            autoBalanceCoreGroups = coreRrnGroups;
            autoBalanceThirdPartyGroups = thirdPartyRrnGroups;
            matchResult = balanceMatcher.confirmBalances(processingDate, moduleType, coreRrnGroups, thirdPartyRrnGroups);

            Set<String> matchedCoreKeys = matchResult.coreToThirdParty.keySet();
            Set<String> matchedThirdPartyKeys = new HashSet<>(matchResult.coreToThirdParty.values());

            coreRrnGroups.forEach((groupKey, dupKeyToTxn) ->
                    dupKeyToTxn.forEach((dupKey, txn) -> {
                        if (!matchedCoreKeys.contains(dupKey)) unmatchedCore.add(txn);
                    }));
            thirdPartyRrnGroups.forEach((groupKey, dupKeyToTxn) ->
                    dupKeyToTxn.forEach((dupKey, txn) -> {
                        if (!matchedThirdPartyKeys.contains(dupKey)) unmatchedThirdParty.add(txn);
                    }));


        } else if (hasManyToManyMatching) {

            allCoreTransactionsByDupKey = new ConcurrentHashMap<>(uniqueCoreTransactions);
            Map<String, Transactions> finalAllCoreTransactionsByDupKey = allCoreTransactionsByDupKey;
            AtomicInteger coreDupCounter = new AtomicInteger();
            coreDuplicates.forEach(txn -> {
                String key = coreKeyFn.apply(txn);
                if (key != null) finalAllCoreTransactionsByDupKey.put(key + "_dup_" + coreDupCounter.incrementAndGet(), txn);
            });

            allThirdPartyTransactionsByDupKey = new ConcurrentHashMap<>(uniqueThirdPartyTransactions);
            Map<String, Transactions> finalAllThirdPartyTransactionsByDupKey = allThirdPartyTransactionsByDupKey;
            AtomicInteger tpDupCounter = new AtomicInteger();
            thirdPartyDuplicates.forEach(txn -> {
                String key = tpKeyFn.apply(txn);
                if (key != null) finalAllThirdPartyTransactionsByDupKey.put(key + "_dup_" + tpDupCounter.incrementAndGet(), txn);
            });

            boolean bypassNormalMatching = Boolean.TRUE.equals(moduleType.getByPassNormalMatching());

            if (bypassNormalMatching) {
                matchResult = reconcileMany(finalAllCoreTransactionsByDupKey, finalAllThirdPartyTransactionsByDupKey,
                        tpis, rules, coreDuplicates, thirdPartyDuplicates, processingDate, coreKeyFn, tpKeyFn,  sessionId, creditAmortizationEnabled);
            }
            else {
                matchResult = processManyToMany(allCoreTransactionsByDupKey, allThirdPartyTransactionsByDupKey, tpis, rules,
                        coreDuplicates, thirdPartyDuplicates, glNumberMatchWithStatementAccount, processingDate, coreKeyFn, tpKeyFn,
                        isStreamEnabled, isMultiPairerResolution, sessionId, creditAmortizationEnabled);
            }

            Set<String> matchedCoreKeys = matchResult.coreToThirdParty.keySet();
            Set<String> matchedThirdPartyKeys = new HashSet<>(matchResult.coreToThirdParty.values());
            for (Map.Entry<String, Transactions> entry : allCoreTransactionsByDupKey.entrySet()) {
                if (!matchedCoreKeys.contains(entry.getKey())) unmatchedCore.add(entry.getValue());
            }
            for (Map.Entry<String, Transactions> entry : allThirdPartyTransactionsByDupKey.entrySet()) {
                if (!matchedThirdPartyKeys.contains(entry.getKey())) unmatchedThirdParty.add(entry.getValue());
            }
        } else {
            matchResult = matchRecordsOneToOne(uniqueCoreTransactions, uniqueThirdPartyTransactions,
                    tpis, rules, glNumberMatchWithStatementAccount, processingDate, tpKeyFn,
                    isStreamEnabled, isMultiPairerResolution, sessionId, creditAmortizationEnabled);

            Set<String> matchedThirdPartyKeys = new HashSet<>(matchResult.coreToThirdParty.values());

            for (Map.Entry<String, Transactions> entry : uniqueCoreTransactions.entrySet()) {
                if (!matchResult.coreToThirdParty.containsKey(entry.getKey())) unmatchedCore.add(entry.getValue());
            }

            for (Map.Entry<String, Transactions> entry : uniqueThirdPartyTransactions.entrySet()) {
                if (!matchedThirdPartyKeys.contains(entry.getKey())) unmatchedThirdParty.add(entry.getValue());
            }

            unmatchedCore.addAll(coreDuplicates);
            unmatchedThirdParty.addAll(thirdPartyDuplicates);
        }

        if (!unmatchedCore.isEmpty() || !unmatchedThirdParty.isEmpty()) {
            reconStatusService.classifyRecords(unmatchedCore, unmatchedThirdParty, moduleType.getId(), processingDate, Objects.isNull(session) ? null : session.getId());
        }

        if (applyVarianceCheck && (!unmatchedCore.isEmpty() || !unmatchedThirdParty.isEmpty()) && !moduleType.getReconType().equals(ReconType.BRANCH)) {
            boolean isNostro = ReconType.NOSTROS.equals(moduleType.getReconType());

            Map<String, Boolean> carriedForwardByStatus = isNostro ? null : reconStatusService.getStatusCarry(moduleType.getId());

            for (Transactions txn : unmatchedCore) {
                if (isNostro || isCarriedForward(txn, carriedForwardByStatus)) {
                    varianceTracking.recordUnmatchedTxn(txn.getGlMaintenance(), SourceType.SOURCE, txn.getTranType(), txn.getTranAmount());
                }
            }
            for (Transactions txn : unmatchedThirdParty) {
                if (isNostro || isCarriedForward(txn, carriedForwardByStatus)) {
                    varianceTracking.recordUnmatchedTxn(txn.getGlMaintenance(), SourceType.DESTINATION, txn.getTranType(), txn.getTranAmount());
                }
            }
        }
        
        if (allCoreTransactionsByDupKey == null) {
            allCoreTransactionsByDupKey = new ConcurrentHashMap<>(uniqueCoreTransactions);
        }
        if (allThirdPartyTransactionsByDupKey == null) {
            allThirdPartyTransactionsByDupKey = new ConcurrentHashMap<>(uniqueThirdPartyTransactions);
        }

        creditService.flushLedgerEntries();
        persistResults(moduleType, allCoreTransactionsByDupKey, allThirdPartyTransactionsByDupKey, matchResult, unmatchedCore, unmatchedThirdParty, chargesCore, chargesThirdParty, bridgeRecords);

        if (Objects.equals(moduleType.getReconType(), ReconType.PESALINK) && session != null) {
            String reconDateStr = processingDate.toInstant()
                    .atZone(java.time.ZoneId.of("Africa/Nairobi"))
                    .toLocalDate().toString();
            boundaryHandler.pushReconComplete(moduleType.getId(), session.getId(), reconDateStr);
        }
        varianceTracking.persistAllVariances(gls, processingDate);
        if (applyVarianceCheck) {
            try {
                if (autoBalanceMatching) {
                    varianceTracking.persistAutoBalanceVariances(processingDate, autoBalanceCoreGroups, autoBalanceThirdPartyGroups);
                    return;
                }

                Map<Long, UnmatchedTotals> unmatchedPerGl = varianceTracking.getUnmatchedTotalsPerGl();
                Map<Long, List<GLBalance>> balancesByGl = allGlBalances.stream().collect(Collectors.groupingBy(b -> b.getGlMaintenance().getId()));
                Map<Long, BigDecimal> sourceClosingByGl = new HashMap<>();
                Map<Long, BigDecimal> destClosingByGl   = new HashMap<>();
                Map<Long, BigDecimal> netVarianceByGl   = new HashMap<>();

                for (GlMaintenance gl : gls) {
                    UnmatchedTotals totals = unmatchedPerGl.get(gl.getId());
                    if (totals == null) {
                        log.warn("No unmatched totals found for GL={}, skipping variance computation", gl.getGlName());
                        continue;
                    }

                    List<GLBalance> glBalanceList = balancesByGl.getOrDefault(gl.getId(), Collections.emptyList());
                    BigDecimal sourceClosing = glBalanceList.stream()
                            .filter(b -> SourceType.SOURCE.equals(b.getSourceType()))
                            .map(b -> BigDecimal.valueOf(b.getClosingBalance()))
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

                    BigDecimal destClosing = glBalanceList.stream()
                            .filter(b -> SourceType.DESTINATION.equals(b.getSourceType()))
                            .map(b -> BigDecimal.valueOf(b.getClosingBalance()))
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

                    BigDecimal netVariance = switch (moduleType.getReconType()) {
                        case NOSTROS -> varianceCalculationService.computeNetVariance(
                                totals.sourceCredits(), totals.sourceDebits(), totals.destCredits(), totals.destDebits(),
                                sourceClosing, destClosing, moduleType);
                        case MOBILE -> computeNetVariance2(
                                totals.sourceCredits(), totals.sourceDebits(), totals.destCredits(), totals.destDebits(),
                                sourceClosing, destClosing);
                        case CARDS -> computeNetVariance3(
                                totals.sourceCredits(), totals.sourceDebits(), totals.destCredits(), totals.destDebits(),
                                sourceClosing, destClosing);
                        default -> computeNetVariance(
                                totals.sourceCredits(), totals.sourceDebits(), totals.destCredits(), totals.destDebits(),
                                sourceClosing, destClosing);
                    };

                    sourceClosingByGl.put(gl.getId(), sourceClosing);
                    destClosingByGl.put(gl.getId(), destClosing);
                    netVarianceByGl.put(gl.getId(), netVariance);
                }

                varianceTracking.persistUnmatchedVariances(gls, processingDate, sourceClosingByGl, destClosingByGl, netVarianceByGl);

            } catch (Exception e) {
                log.error("Variance check computation failed — recon results unaffected", e);
            }
        }

    }

    private boolean isCarriedForward(Transactions txn, Map<String, Boolean> carriedForwardByStatus) {
        Boolean flag = carriedForwardByStatus.get(txn.getStatus());
        return flag == null || flag;
    }


    private MatchResult processManyToMany(Map<String, Transactions> coreMap, Map<String, Transactions> thirdPartyMap, List<TransactionPairIdentifier> tpis, List<MatchingRuleConfig> rules, List<Transactions> coreDuplicates, List<Transactions> thirdPartyDuplicates, boolean glNumberMatchWithStatementAccount, Date processingDate, Function<Transactions, String> coreKeyFn, Function<Transactions, String> tpKeyFn, boolean isStreamEnabled, boolean isMultiPairerResolution, Long sessionId, boolean creditAmortizationEnabled) {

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
                tpis, rules, glNumberMatchWithStatementAccount, processingDate, tpKeyFn,
                isStreamEnabled, isMultiPairerResolution, sessionId, creditAmortizationEnabled);


        Set<String> matchedCoreKeys = oneToOneResult.coreToThirdParty.keySet();
        Set<String> matchedThirdPartyKeys = new HashSet<>(oneToOneResult.coreToThirdParty.values());

        TransactionPairIdentifier primaryTpi = tpis.getFirst();
        List<Transactions> coreCandidates = subtractMatched(coreMap, matchedCoreKeys, coreDuplicates);
        List<Transactions> tpCandidates = subtractMatched(thirdPartyMap, matchedThirdPartyKeys, thirdPartyDuplicates);

        Grams.EngineResult engineResult = grams.group(coreCandidates, tpCandidates, primaryTpi, coreKeyFn, tpKeyFn);

        BigDecimal tolerance = resolveTolerance(rules, coreMap);


        MatchResult manyToManyResult = findManyToManyMatches(engineResult.coreGroups, engineResult.thirdPartyGroups, processingDate, tolerance, sessionId, creditAmortizationEnabled);
        log.info("DONE MANY TO MANY MATCHING");

        return combineMatchResults(oneToOneResult, manyToManyResult);
    }


    private BigDecimal resolveTolerance(List<MatchingRuleConfig> rules, Map<String, Transactions> coreMap) {
        BigDecimal tolerance = BigDecimal.ZERO;
        if (!rules.isEmpty()) {
            MatchingRuleConfig ruleConfig = rules.getFirst();
            Transactions firstCore = coreMap.isEmpty() ? null : coreMap.values().iterator().next();
            GlMaintenance gl = firstCore != null ? firstCore.getGlMaintenance() : null;

            if (gl != null && gl.getTolerance() != null && gl.getTolerance().compareTo(BigDecimal.ZERO) > 0) {
                tolerance = gl.getTolerance();
            } else {
                tolerance = ruleConfig.getTolerance() != null ? ruleConfig.getTolerance() : BigDecimal.ZERO;
            }
        }
        return tolerance;
    }


    private MatchResult matchRecordsOneToOne(Map<String, Transactions> uniqueCoreTxns, Map<String, Transactions> uniqueThirdPartyTxns, List<TransactionPairIdentifier> tpis, List<MatchingRuleConfig> rules, boolean glNumberMatchWithStatementAccount, Date processingDate, Function<Transactions, String> tpKeyFn, boolean isStreamEnabled, boolean isMultiPairerResolution, Long sessionId, boolean creditAmortizationEnabled) {
        MatchResult result = new MatchResult();
        Map<String, Transactions> availableThirdParty = new ConcurrentHashMap<>(uniqueThirdPartyTxns);

        Map<Transactions, String> thirdToKey = new ConcurrentHashMap<>();
        for (Map.Entry<String, Transactions> e : availableThirdParty.entrySet()) {
            thirdToKey.put(e.getValue(), e.getKey());
        }

        Map<String, Map<String, List<Transactions>>> perTpiIndex = buildPerTpiIndex(availableThirdParty, tpis);

        int totalCoreTxns = uniqueCoreTxns.size();
        int processedCoreTxns = 0;
        int lastReportedMatchPercent = 60;
        List<Transactions> allCoreTxnsList = new ArrayList<>(uniqueCoreTxns.values());
        Map<String, PairFinder> tpiContainsIndexes = buildIndexes(availableThirdParty, allCoreTxnsList, tpis);
        Map<String, PairFinder> mrcContainsIndexes = buildMrcIndexes(allCoreTxnsList, availableThirdParty, rules);

        for (Map.Entry<String, Transactions> entry : uniqueCoreTxns.entrySet()) {
            String coreKey = entry.getKey();
            Transactions coreTxn = entry.getValue();

            long lockKey = ReconHelperMethods.buildLockKey(coreTxn.getGlMaintenance().getModuleType().getId());
            lockRegistry.updateActivity(lockKey);

            if (isMultiPairerResolution) {
                //Document 9
                processWithMultiPairerResolution(coreTxn, coreKey, availableThirdParty, tpis, rules,
                        glNumberMatchWithStatementAccount, processingDate, tpKeyFn,
                        perTpiIndex, thirdToKey, isStreamEnabled, result, sessionId, creditAmortizationEnabled, mrcContainsIndexes, tpiContainsIndexes);
            } else {
                //Document 10
                processWithSinglePairer(coreTxn, coreKey, availableThirdParty, tpis, rules,
                        glNumberMatchWithStatementAccount, processingDate, tpKeyFn,
                        perTpiIndex, thirdToKey, isStreamEnabled, result, sessionId, creditAmortizationEnabled, mrcContainsIndexes, tpiContainsIndexes);
            }

            processedCoreTxns++;
            if (totalCoreTxns > 0) {
                int percent = Math.min(60 + (int) Math.round((processedCoreTxns / (double) totalCoreTxns) * 15), 75);
                if (percent > lastReportedMatchPercent) {
                    lastReportedMatchPercent = percent;
                    reconProgressTracker.update(coreTxn.getGlMaintenance().getModuleType().getId(),
                            "Matching and classifying transactions", percent);
                }
            }
        }

        return result;
    }


    private void processWithMultiPairerResolution(Transactions coreTxn, String coreKey, Map<String, Transactions> availableThirdParty, List<TransactionPairIdentifier> tpis, List<MatchingRuleConfig> rules, boolean glNumberMatchWithStatementAccount, Date processingDate, Function<Transactions, String> tpKeyFn, Map<String, Map<String, List<Transactions>>> perTpiIndex, Map<Transactions, String> thirdToKey, boolean isStreamEnabled, MatchResult result, Long sessionId, boolean creditAmortizationEnabled, Map<String, PairFinder> mrcContainsIndexes, Map<String, PairFinder> tpiContainsIndexes) {

        List<Transactions> candidates = findPairers(coreTxn, availableThirdParty, tpis, perTpiIndex, thirdToKey, isStreamEnabled, tpiContainsIndexes);

        String failureReason = null;
        String failureDescription = null;
        Transactions matchedPairer = null;

        for (Transactions candidate : candidates) {
            String thirdKey = thirdToKey.get(candidate);
            if (thirdKey == null || !availableThirdParty.containsKey(thirdKey)) continue;

            GlMaintenance coreGl = coreTxn.getGlMaintenance();
            String ruleFailure = evaluateRules(coreTxn, candidate, rules, coreGl, mrcContainsIndexes);
            if (ruleFailure != null) {
                failureReason = ruleFailure;
                failureDescription = ruleFailure;
                continue;
            }

            GlMaintenance thirdPartyGl = candidate.getGlMaintenance();
            if (glNumberMatchWithStatementAccount) {
                ReconHelperMethods.Validator validator =
                        helperMethods.validator(coreTxn, candidate, coreGl, thirdPartyGl);
                if (!validator.isValid()) {
                    failureReason = "WRONG_ACCOUNT: " + validator.errorDescription();
                    failureDescription = null;
                    continue;
                }
            }

            matchedPairer = candidate;
            break; //unblock
        }

        applyMatchOutcome(coreTxn, coreKey, matchedPairer, failureReason, failureDescription,
                availableThirdParty, tpis, tpKeyFn, processingDate, result, sessionId, creditAmortizationEnabled);
    }


    private void processWithSinglePairer(Transactions coreTxn, String coreKey, Map<String, Transactions> availableThirdParty, List<TransactionPairIdentifier> tpis, List<MatchingRuleConfig> rules, boolean glNumberMatchWithStatementAccount, Date processingDate, Function<Transactions, String> tpKeyFn, Map<String, Map<String, List<Transactions>>> perTpiIndex, Map<Transactions, String> thirdToKey, boolean isStreamEnabled, MatchResult result, Long sessionId, boolean creditAmortizationEnabled, Map<String, PairFinder> mrcContainsIndexes, Map<String, PairFinder> tpiContainsIndexes) {

        Optional<Transactions> matchedThirdParty = findPairer(coreTxn, availableThirdParty, tpis, perTpiIndex, thirdToKey, isStreamEnabled, tpiContainsIndexes);

        if (matchedThirdParty.isPresent()) {
            Transactions thirdPartyTxn = matchedThirdParty.get();
            String thirdKey = tpKeyFn.apply(thirdPartyTxn);

            if (thirdKey == null) return;

            availableThirdParty.remove(thirdKey);

            Optional<String> failedField = ruleCheck(coreTxn, thirdPartyTxn, rules, mrcContainsIndexes);
            if (failedField.isPresent()) {
                markAsPending(coreTxn, "RULE MISMATCH", "Rule mismatch on field: " + failedField.get());
                return;
            }

            GlMaintenance coreGl = coreTxn.getGlMaintenance();
            if (checkAllTolerances(coreTxn, thirdPartyTxn, rules, coreGl)) {
                markAsPending(coreTxn, "AMOUNT MISMATCH", "Amount tolerance exceeded on column");
                return;
            }

            GlMaintenance thirdPartyGl = thirdPartyTxn.getGlMaintenance();
            if (glNumberMatchWithStatementAccount) {
                ReconHelperMethods.Validator validator =
                        helperMethods.validator(coreTxn, thirdPartyTxn, coreGl, thirdPartyGl);
                if (!validator.isValid()) {
                    markAsPending(coreTxn, "WRONG_ACCOUNT: " + validator.errorDescription(), null);
                    markAsPending(thirdPartyTxn, "WRONG_ACCOUNT: " + validator.errorDescription(), null);
                    return;
                }
            }
            String conditionFailure = conditionChecker(coreTxn, thirdPartyTxn, rules);
            if (conditionFailure != null) {
                availableThirdParty.put(thirdKey, thirdPartyTxn);
                markAsPending(coreTxn, conditionFailure, conditionFailure);
                return;
            }


            applyMatchOutcome(coreTxn, coreKey, thirdPartyTxn, null, null,
                    availableThirdParty, tpis, tpKeyFn, processingDate, result, sessionId, creditAmortizationEnabled);
        } else {
            markAsPending(coreTxn, "Pairing failed on: " + tpis.stream()
                    .map(TransactionPairIdentifier::getSourceColumn)
                    .collect(Collectors.joining(", ")), "PAIRING FAILED");
        }
    }


    private void applyMatchOutcome(Transactions coreTxn, String coreKey, Transactions correspondingRecord, String failureReason, String failureDescription, Map<String, Transactions> availableThirdParty, List<TransactionPairIdentifier> tpis, Function<Transactions, String> tpKeyFn, Date processingDate, MatchResult result, Long sessionId, boolean creditAmortizationEnabled) {

        if (correspondingRecord != null) {
            String thirdKey = tpKeyFn.apply(correspondingRecord);
            availableThirdParty.remove(thirdKey);

            if (creditAmortizationEnabled) {
                creditService.processCreditAmortizationGroup(Map.of(coreKey, coreTxn), Map.of(thirdKey, correspondingRecord),
                        result, coreKey, processingDate, sessionId);
            } else {
                GlMaintenance coreGl = coreTxn.getGlMaintenance();
                GlMaintenance thirdPartyGl = correspondingRecord.getGlMaintenance();
                result.coreToThirdParty.put(coreKey, thirdKey);
                result.matchedByRule.put(coreKey, getMatchingRuleName(tpis, coreTxn, correspondingRecord));
                buildMatchedTransactionOneToOne(coreTxn, correspondingRecord, getMatchingRuleName(tpis, coreTxn, correspondingRecord), processingDate, sessionId);
                buildMatchedTransactionOneToOne(correspondingRecord, coreTxn, getMatchingRuleName(tpis, coreTxn, correspondingRecord), processingDate, sessionId);
                trackVarianceForMatch(coreTxn, correspondingRecord, coreGl, thirdPartyGl);
            }
        } else {
            if (failureReason != null) {
                markAsPending(coreTxn, failureReason, failureDescription);
            } else {
                markAsPending(coreTxn, "Pairing failed on: " + tpis.stream()
                        .map(TransactionPairIdentifier::getSourceColumn)
                        .collect(Collectors.joining(", ")), "PAIRING FAILED");
            }
        }
    }


    private Map<String, Map<String, List<Transactions>>> buildPerTpiIndex(Map<String, Transactions> availableThirdParty, List<TransactionPairIdentifier> tpis) {
        Map<String, Map<String, List<Transactions>>> index = new HashMap<>();

        List<TransactionPairIdentifier> indexable = tpis.stream()
                .filter(this::isIndexable)
                .toList();

        if (indexable.isEmpty()) return index;

        for (TransactionPairIdentifier tpi : indexable) {
            index.put(tpiId(tpi), new HashMap<>());
        }


        for (Transactions tp : availableThirdParty.values()) {
            for (TransactionPairIdentifier tpi : indexable) {
                String id = tpiId(tpi);
                Map<String, List<Transactions>> idx = index.get(id);

                Operator op = tpi.getOperator();
                switch (op) {
                    case EQUALS -> {
                        String key = wrapKey(computeThirdPartyKeyForTpi(tp, tpi));
                        idx.computeIfAbsent(key, k -> new ArrayList<>()).add(tp);
                    }
                    case NOT_EQUALS -> {

                        String allKey = "__ALL__";
                        idx.computeIfAbsent(allKey, k -> new ArrayList<>()).add(tp);
                        String key = wrapKey(computeThirdPartyKeyForTpi(tp, tpi));
                        idx.computeIfAbsent(key, k -> new ArrayList<>()).add(tp);
                    }
                    case EMPTY, NOT_EMPTY -> {
                        String key = computeThirdPartyKeyForTpi(tp, tpi);
                        idx.computeIfAbsent(key, k -> new ArrayList<>()).add(tp);
                    }
                    case MATCH_REGEX -> {
                        String key = computeThirdPartyKeyForTpi(tp, tpi);
                        if (key != null) {
                            key = wrapKey(key);
                            idx.computeIfAbsent(key, k -> new ArrayList<>()).add(tp);
                        }
                    }
                    case NOT_MATCH_REGEX -> {
                        String allKey = "__ALL__";
                        idx.computeIfAbsent(allKey, k -> new ArrayList<>()).add(tp);
                        String key = computeThirdPartyKeyForTpi(tp, tpi);
                        if (key != null) {
                            key = wrapKey(key);
                            idx.computeIfAbsent(key, k -> new ArrayList<>()).add(tp);
                        }
                    }
                    case CONTAINS, NOT_CONTAINS -> {
                        String allKey = "__ALL__";
                        idx.computeIfAbsent(allKey, k -> new ArrayList<>()).add(tp);
                        Object dv = getFieldValue(tp, tpi.getDestinationColumn());
                        String low = safeLower(dv);
                        if (low != null) {
                            Set<String> grams = ngrams3(low);
                            for (String g : grams) {
                                idx.computeIfAbsent(g, k -> new ArrayList<>()).add(tp);
                            }
                        }
                    }
                }
            }
        }

        return index;
    }


    private boolean isIndexable(TransactionPairIdentifier tpi) {
        Operator op = tpi.getOperator();
        if (op == Operator.EQUALS) return true;
        if (op == Operator.EMPTY || op == Operator.NOT_EMPTY) return true;
        if (op == Operator.MATCH_REGEX && tpi.getValue() != null && tpi.getPairGroup() != null) {
            return true;
        }
        if (op == Operator.NOT_EQUALS) return true;
        if (op == Operator.NOT_MATCH_REGEX && tpi.getValue() != null && tpi.getPairGroup() != null) return true;
        return op == Operator.CONTAINS || op == Operator.NOT_CONTAINS;
    }

    private String tpiId(TransactionPairIdentifier tpi) {
        String dst = tpi.getDestinationColumn() != null ? tpi.getDestinationColumn().toLowerCase() : "";
        String op = tpi.getOperator() != null ? tpi.getOperator().name() : "";
        String grp = String.valueOf(tpi.getPairGroup());
        String rx = tpi.getValue() != null ? tpi.getValue() : "";
        return dst + "#" + op + "#" + grp + "#" + rx;
    }

    private String computeThirdPartyKeyForTpi(Transactions tp, TransactionPairIdentifier tpi) {
        Object dv = getFieldValue(tp, tpi.getDestinationColumn());

        return getStringForTPI(tpi, dv);
    }

    private String computeCoreKeyForTpi(Transactions core, TransactionPairIdentifier tpi) {
        Object sv = getFieldValue(core, tpi.getSourceColumn());

        return getStringForTPI(tpi, sv);
    }

    @Nullable
    private String getStringForTPI(TransactionPairIdentifier tpi, Object sv) {
        if (tpi.getOperator() == Operator.EMPTY || tpi.getOperator() == Operator.NOT_EMPTY) {
            String s = sv != null ? sv.toString() : null;
            return (s == null || s.isBlank()) ? "__BLANK__" : "__NON_BLANK__";
        }

        if (sv == null) return null;

        if (tpi.getOperator() == Operator.EQUALS) {
            return sv.toString();
        }
        if ((tpi.getOperator() == Operator.MATCH_REGEX || tpi.getOperator() == Operator.CONTAINS)
                && tpi.getValue() != null && tpi.getPairGroup() != null) {
            return extractRegexGroupValue(sv.toString(), tpi.getValue(), tpi.getPairGroup());
        }
        return sv.toString();
    }

    private List<Transactions> subtractMatched(Map<String, Transactions> transactionMap, Set<String> matchedKeys, List<Transactions> duplicates) {
        List<Transactions> out = new ArrayList<>();
        for (var entry : transactionMap.entrySet()) {
            if (!matchedKeys.contains(entry.getKey())) out.add(entry.getValue());
        }
        out.addAll(duplicates);
        return out;
    }

    private String extractRegexGroupValue(String input, String regex, Integer group) {
        if (input == null || regex == null || group == null) return null;
        try {
            Pattern p = Pattern.compile(regex);
            Matcher m = p.matcher(input);
            if (m.find() && group <= m.groupCount()) {
                return m.group(group);
            }
        } catch (Exception ignored) {
        }
        return null;
    }


    private String wrapKey(String key) {
        return key == null ? "__NULL__" : key;
    }

    private String safeLower(Object o) {
        if (o == null) return null;
        String s = o.toString();
        return s == null ? null : s.toLowerCase();
    }

    private Set<String> ngrams3(String s) {
        Set<String> out = new HashSet<>();
        if (s == null) return out;
        int n = 3;
        if (s.length() < n) return out;
        for (int i = 0; i <= s.length() - n; i++) {
            out.add(s.substring(i, i + n));
        }
        return out;
    }

    private List<Transactions> subtractList(List<Transactions> all, List<Transactions> toRemove) {
        if (all == null || all.isEmpty()) return Collections.emptyList();
        if (toRemove == null || toRemove.isEmpty()) return new ArrayList<>(all);
        Set<Transactions> rm = new HashSet<>(toRemove);
        List<Transactions> result = new ArrayList<>(all.size());
        for (Transactions t : all) {
            if (!rm.contains(t)) result.add(t);
        }
        return result;
    }

    private List<Transactions> intersectBuckets(Map<String, List<Transactions>> idx, Set<String> keys) {
        List<Transactions> result = null;
        for (String k : keys) {
            List<Transactions> bucket = idx.get(k);
            if (bucket == null) return Collections.emptyList();
            if (result == null) {
                result = new ArrayList<>(bucket);
            } else {
                Set<Transactions> set = new HashSet<>(bucket);
                result.removeIf(t -> !set.contains(t));
                if (result.isEmpty()) return result;
            }
        }
        return result == null ? Collections.emptyList() : result;
    }

    private List<Transactions> unionBuckets(Map<String, List<Transactions>> idx, Set<String> keys) {
        LinkedHashSet<Transactions> set = new LinkedHashSet<>();
        for (String k : keys) {
            List<Transactions> bucket = idx.get(k);
            if (bucket != null) set.addAll(bucket);
        }
        return new ArrayList<>(set);
    }


    private Optional<String> ruleCheck(Transactions coreTxn, Transactions thirdPartyTxn, List<MatchingRuleConfig> rules, Map<String, PairFinder> mrcIndexes) {
        for (MatchingRuleConfig rule : rules) {
            if (helperMethods.isAmountColumn(rule.getSourceColumn())) {
                Object coreValue = getFieldValue(coreTxn, rule.getSourceColumn());
                Object thirdPartyValue = getFieldValue(thirdPartyTxn, rule.getDestinationColumn());
                if (coreValue instanceof BigDecimal && thirdPartyValue instanceof BigDecimal) {
                    continue;
                }
            }
            if (evaluateMrcOperator(rule, coreTxn, thirdPartyTxn, mrcIndexes)) {
                return Optional.of(rule.getSourceColumn());
            }
        }
        return Optional.empty();
    }

    private boolean checkAllTolerances(Transactions coreTxn, Transactions thirdPartyTxn, List<MatchingRuleConfig> rules, GlMaintenance coreGl) {

        for (MatchingRuleConfig rule : rules) {
            Object coreValue = getFieldValue(coreTxn, rule.getSourceColumn());
            Object thirdPartyValue = getFieldValue(thirdPartyTxn, rule.getDestinationColumn());

            if (!(coreValue instanceof BigDecimal amount1 && thirdPartyValue instanceof BigDecimal amount2)) {
                continue;
            }

            BigDecimal tolerance;
            if (coreGl != null && coreGl.getTolerance() != null && coreGl.getTolerance().compareTo(BigDecimal.ZERO) > 0) {
                tolerance = coreGl.getTolerance();
            } else {
                tolerance = rule.getTolerance() != null ? rule.getTolerance() : BigDecimal.ZERO;
            }

            BigDecimal difference = amount1.subtract(amount2).abs();
            if (difference.compareTo(tolerance) > 0) {
                return true;
            }
        }

        return false;
    }

    private Optional<Transactions> findPairer(Transactions coreTxn, Map<String, Transactions> availableThirdParty, List<TransactionPairIdentifier> tpis, Map<String, Map<String, List<Transactions>>> perTpiIndex, Map<Transactions, String> thirdToKey, boolean isStreamEnabled, Map<String, PairFinder> tpiContainsIndexes) {

        for (TransactionPairIdentifier tpi : tpis) {
            if (expectsValue(tpi.getOperator())) {
                Object coreFieldValue = getFieldValue(coreTxn, tpi.getSourceColumn());
                if (isNullOrBlank(coreFieldValue)) continue;
            }
            String idxId = tpiId(tpi);
            Map<String, List<Transactions>> idx = perTpiIndex.get(idxId);

            List<Transactions> candidates = null;
            Operator op = tpi.getOperator();

            if (op == Operator.CONTAINS) {
                PairFinder pf = tpiContainsIndexes.get(idxId);
                if (pf != null) {
                    Object sv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    candidates = new ArrayList<>(pf.candidates(coreTxn, sv));
                } else if (idx != null) {
                    Object sv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    String low = safeLower(sv);
                    Set<String> coreGrams = ngrams3(low);
                    List<Transactions> dir1 = intersectBuckets(idx, coreGrams);
                    List<Transactions> dir2 = idx.getOrDefault("__ALL__", Collections.emptyList())
                            .stream()
                            .filter(tp -> {
                                String tpVal = safeLower(getFieldValue(tp, tpi.getDestinationColumn()));
                                Set<String> tpGrams = ngrams3(tpVal);
                                return !tpGrams.isEmpty() && coreGrams.containsAll(tpGrams);
                            })
                            .toList();
                    Set<Transactions> combined = new LinkedHashSet<>(dir1);
                    combined.addAll(dir2);
                    candidates = new ArrayList<>(combined);
                }
            } else if (op == Operator.NOT_CONTAINS) {
                PairFinder pf = tpiContainsIndexes.get(idxId);
                if (pf != null && idx != null) {
                    List<Transactions> all = idx.getOrDefault("__ALL__", Collections.emptyList());
                    Object sv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    Set<Transactions> matched = pf.candidates(coreTxn, sv);
                    candidates = all.stream().filter(t -> !matched.contains(t)).toList();
                } else if (idx != null) {
                    String allKey = "__ALL__";
                    List<Transactions> all = idx.get(allKey);
                    Object sv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    String low = safeLower(sv);
                    Set<String> grams = ngrams3(low);
                    if (grams.isEmpty()) {
                        candidates = all;
                    } else {
                        List<Transactions> uni = unionBuckets(idx, grams);
                        candidates = subtractList(all, uni);
                    }
                }
            }else if (idx != null) {
                switch (op) {
                    case EQUALS -> {
                        String key = wrapKey(computeCoreKeyForTpi(coreTxn, tpi));
                        candidates = idx.get(key);
                    }
                    case NOT_EQUALS -> {
                        String allKey = "__ALL__";
                        List<Transactions> all = idx.get(allKey);
                        String key = wrapKey(computeCoreKeyForTpi(coreTxn, tpi));
                        List<Transactions> eq = idx.get(key);
                        candidates = subtractList(all, eq);
                    }
                    case EMPTY, NOT_EMPTY -> {
                        String key = computeCoreKeyForTpi(coreTxn, tpi);
                        candidates = idx.get(key);
                    }
                    case MATCH_REGEX -> {
                        String key = computeCoreKeyForTpi(coreTxn, tpi);
                        candidates = (key != null) ? idx.get(wrapKey(key)) : Collections.emptyList();
                    }
                    case NOT_MATCH_REGEX -> {
                        String allKey = "__ALL__";
                        List<Transactions> all = idx.get(allKey);
                        String key = computeCoreKeyForTpi(coreTxn, tpi);
                        List<Transactions> grp = (key == null) ? Collections.emptyList() : idx.get(wrapKey(key));
                        candidates = subtractList(all, grp);
                    }
                    default -> {}
                }
            }

            if (candidates == null && isStreamEnabled) {
                Optional<Transactions> match = availableThirdParty.values().stream()
                        .filter(third -> {
                            if (expectsValue(op)) {
                                Object tpFieldValue = getFieldValue(third, tpi.getDestinationColumn());
                                if (isNullOrBlank(tpFieldValue)) return false;
                            }
                            Object cv = getFieldValue(coreTxn, tpi.getSourceColumn());
                            Object tv = getFieldValue(third, tpi.getDestinationColumn());
                            return applyOperator(op, cv, tv, tpi.getValue(), tpi.getPairGroup());
                        })
                        .findFirst();
                if (match.isPresent()) return match;
                continue;
            }

            if (!Objects.isNull(candidates) && !candidates.isEmpty()) {
                for (Transactions third : candidates) {
                    String thirdKey = thirdToKey.get(third);
                    if (thirdKey == null || !availableThirdParty.containsKey(thirdKey)) continue;
                    if (expectsValue(op)) {
                        Object tpFieldValue = getFieldValue(third, tpi.getDestinationColumn());
                        if (isNullOrBlank(tpFieldValue)) continue;
                    }
                    Object cv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    Object tv = getFieldValue(third, tpi.getDestinationColumn());
                    if (applyOperator(op, cv, tv, tpi.getValue(), tpi.getPairGroup())) {
                        return Optional.of(third);
                    }
                }
            }
        }
        return Optional.empty();
    }

    private List<Transactions> findPairers(Transactions coreTxn, Map<String, Transactions> availableThirdParty, List<TransactionPairIdentifier> tpis, Map<String, Map<String, List<Transactions>>> perTpiIndex, Map<Transactions, String> thirdToKey, boolean isStreamEnabled, Map<String, PairFinder> tpiContainsIndexes) {

        List<Transactions> results = new ArrayList<>();

        for (TransactionPairIdentifier tpi : tpis) {
            if (expectsValue(tpi.getOperator())) {
                Object coreFieldValue = getFieldValue(coreTxn, tpi.getSourceColumn());
                if (isNullOrBlank(coreFieldValue)) {
                    continue;
                }
            }
            String idxId = tpiId(tpi);
            Map<String, List<Transactions>> idx = perTpiIndex.get(idxId);

            List<Transactions> candidates = null;
            Operator op = tpi.getOperator();

            if (op == Operator.CONTAINS) {
                PairFinder pf = tpiContainsIndexes.get(idxId);
                if (pf != null) {
                    Object sv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    candidates = new ArrayList<>(pf.candidates(coreTxn, sv));
                } else if (idx != null) {
                    Object sv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    String low = safeLower(sv);
                    Set<String> coreGrams = ngrams3(low);
                    List<Transactions> dir1 = intersectBuckets(idx, coreGrams);
                    List<Transactions> dir2 = idx.getOrDefault("__ALL__", Collections.emptyList())
                            .stream()
                            .filter(tp -> {
                                String tpVal = safeLower(getFieldValue(tp, tpi.getDestinationColumn()));
                                Set<String> tpGrams = ngrams3(tpVal);
                                return !tpGrams.isEmpty() && coreGrams.containsAll(tpGrams);
                            })
                            .toList();
                    Set<Transactions> combined = new LinkedHashSet<>(dir1);
                    combined.addAll(dir2);
                    candidates = new ArrayList<>(combined);
                }
            } else if (op == Operator.NOT_CONTAINS) {
                PairFinder pf = tpiContainsIndexes.get(idxId);
                if (pf != null && idx != null) {
                    List<Transactions> all = idx.getOrDefault("__ALL__", Collections.emptyList());
                    Object sv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    Set<Transactions> matched = pf.candidates(coreTxn, sv);
                    candidates = all.stream().filter(t -> !matched.contains(t)).toList();
                } else if (idx != null) {
                    String allKey = "__ALL__";
                    List<Transactions> all = idx.get(allKey);
                    Object sv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    String low = safeLower(sv);
                    Set<String> grams = ngrams3(low);
                    if (grams.isEmpty()) {
                        candidates = all;
                    } else {
                        List<Transactions> uni = unionBuckets(idx, grams);
                        candidates = subtractList(all, uni);
                    }
                }
            } else if (idx != null) {
                switch (op) {
                    case EQUALS -> {
                        String key = wrapKey(computeCoreKeyForTpi(coreTxn, tpi));
                        candidates = idx.get(key);
                    }
                    case NOT_EQUALS -> {
                        String allKey = "__ALL__";
                        List<Transactions> all = idx.get(allKey);
                        String key = wrapKey(computeCoreKeyForTpi(coreTxn, tpi));
                        List<Transactions> eq = idx.get(key);
                        candidates = subtractList(all, eq);
                    }
                    case EMPTY, NOT_EMPTY -> {
                        String key = computeCoreKeyForTpi(coreTxn, tpi);
                        candidates = idx.get(key);
                    }
                    case MATCH_REGEX -> {
                        String key = computeCoreKeyForTpi(coreTxn, tpi);
                        if (key != null) {
                            key = wrapKey(key);
                            candidates = idx.get(key);
                        } else {
                            candidates = Collections.emptyList();
                        }
                    }
                    case NOT_MATCH_REGEX -> {
                        String allKey = "__ALL__";
                        List<Transactions> all = idx.get(allKey);
                        String key = computeCoreKeyForTpi(coreTxn, tpi);
                        List<Transactions> grp = (key == null) ? Collections.emptyList() : idx.get(wrapKey(key));
                        candidates = subtractList(all, grp);
                    }
                    default -> {}
                }
            }

            if (candidates == null && isStreamEnabled) {
                availableThirdParty.values().stream()
                        .filter(third -> {
                            if (expectsValue(op)) {
                                Object tpFieldValue = getFieldValue(third, tpi.getDestinationColumn());
                                if (isNullOrBlank(tpFieldValue)) {
                                    return false;
                                }
                            }
                            Object cv = getFieldValue(coreTxn, tpi.getSourceColumn());
                            Object tv = getFieldValue(third, tpi.getDestinationColumn());
                            return applyOperator(op, cv, tv, tpi.getValue(), tpi.getPairGroup());
                        })
                        .forEach(results::add);
                continue;
            }

            if (candidates != null && !candidates.isEmpty()) {
                for (Transactions third : candidates) {
                    String thirdKey = thirdToKey.get(third);
                    if (thirdKey == null || !availableThirdParty.containsKey(thirdKey)) continue;
                    if (expectsValue(op)) {
                        Object tpFieldValue = getFieldValue(third, tpi.getDestinationColumn());
                        if (isNullOrBlank(tpFieldValue)) {
                            continue;
                        }
                    }

                    Object cv = getFieldValue(coreTxn, tpi.getSourceColumn());
                    Object tv = getFieldValue(third, tpi.getDestinationColumn());
                    if (applyOperator(op, cv, tv, tpi.getValue(), tpi.getPairGroup())) {
                        results.add(third);
                    }
                }
            }
        }
        return results;
    }

    private boolean applyOperator(Operator operator, Object sourceColumnValue, Object destinationColumnValue, String value, Integer group) {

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

    private void markAsPending(Transactions transaction, String exceptionReason, String description) {
        transaction.setExceptionReason(exceptionReason);
        transaction.setDescription(description);
    }


    private String getMatchingRuleName(List<TransactionPairIdentifier> tpis, Transactions coreTxn, Transactions thirdPartyTxn) {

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

    private void trackVarianceForMatch(Transactions coreTxn, Transactions thirdPartyTxn, GlMaintenance coreGl, GlMaintenance thirdPartyGl) {

        if (coreGl != null && coreTxn.getTranAmount() != null && coreTxn.getTranType() != null) {
            varianceTracking.recordMatchedTxn(coreGl, coreTxn.getTranType(), coreTxn.getTranAmount());
        }
        if (thirdPartyGl != null && thirdPartyTxn.getTranAmount() != null && thirdPartyTxn.getTranType() != null) {
            varianceTracking.recordMatchedTxn(thirdPartyGl, thirdPartyTxn.getTranType(), thirdPartyTxn.getTranAmount());
        }
    }


    private MatchResult reconcileMany(Map<String, Transactions> coreMap, Map<String, Transactions> thirdPartyMap, List<TransactionPairIdentifier> tpis, List<MatchingRuleConfig> rules, List<Transactions> coreDuplicates, List<Transactions> thirdPartyDuplicates, Date processingDate, Function<Transactions, String> coreKeyFn, Function<Transactions, String> tpKeyFn, Long sessionId, boolean creditAmortizationEnabled) {
        TransactionPairIdentifier primaryTpi = tpis.getFirst();

        List<Transactions> coreCandidates = new ArrayList<>(coreMap.values());
        coreCandidates.addAll(coreDuplicates);
        List<Transactions> tpCandidates = new ArrayList<>(thirdPartyMap.values());
        tpCandidates.addAll(thirdPartyDuplicates);

        Grams.EngineResult engineResult = grams.group(coreCandidates, tpCandidates, primaryTpi, coreKeyFn, tpKeyFn);

        BigDecimal tolerance = resolveTolerance(rules, coreMap);

        return findManyToManyMatches(engineResult.coreGroups, engineResult.thirdPartyGroups, processingDate, tolerance, sessionId, creditAmortizationEnabled);
    }

    private MatchResult findManyToManyMatches(Map<String, Map<String, Transactions>> coreCombinedMap, Map<String, Map<String, Transactions>> thirdPartyCombinedMap, Date processingDate, BigDecimal tolerance, Long sessionId, boolean creditAmortizationEnabled) {

        MatchResult matchResult = new MatchResult();

        for (String groupKey : coreCombinedMap.keySet()) {
            Map<String, Transactions> thirdPartyGroup = thirdPartyCombinedMap.get(groupKey);
            if (thirdPartyGroup == null) continue;
            Map<String, Transactions> coreGroup = coreCombinedMap.get(groupKey);

            if (creditAmortizationEnabled) {
                creditService.processCreditAmortizationGroup(coreGroup, thirdPartyGroup, matchResult, groupKey, processingDate, sessionId);
            } else if (groupAmountsMatch(coreGroup.values(), thirdPartyGroup.values(), tolerance)) {
                markGroupAsMatched(coreGroup, thirdPartyGroup, matchResult, groupKey, processingDate, sessionId);
            } else {
                markGroupAsPartialMatch(coreGroup.values(), thirdPartyGroup.values());
            }
        }
        return matchResult;
    }

    private void markGroupAsMatched(Map<String, Transactions> coreGroup, Map<String, Transactions> thirdPartyGroup, MatchResult matchResult, String groupKey, Date processingDate, Long sessionId) {

        List<String> coreKeys = new ArrayList<>(coreGroup.keySet());
        List<String> tpKeys = new ArrayList<>(thirdPartyGroup.keySet());
        int max = Math.max(coreKeys.size(), tpKeys.size());

        for (int i = 0; i < max; i++) {
            String tpKey = tpKeys.get(i % tpKeys.size());
            if (i < coreKeys.size()) {
                String coreKey = coreKeys.get(i);
                matchResult.coreToThirdParty.put(coreKey, tpKey);
                matchResult.matchedByRule.put(coreKey, "MANY_TO_MANY");
            } else {
                matchResult.coreToThirdParty.put("__syn_" + groupKey + "_" + i, tpKey);
            }
        }

        for (Transactions core : coreGroup.values()) {
            buildMatchedTransaction(core, processingDate, sessionId);
            GlMaintenance coreGl = core.getGlMaintenance();
            if (coreGl != null && core.getTranAmount() != null && core.getTranType() != null) {
                varianceTracking.recordMatchedTxn(coreGl, core.getTranType(), core.getTranAmount());
            }
        }
        for (Transactions tp : thirdPartyGroup.values()) {
            buildMatchedTransaction(tp, processingDate, sessionId);
            GlMaintenance tpGl = tp.getGlMaintenance();
            if (tpGl != null && tp.getTranAmount() != null && tp.getTranType() != null) {
                varianceTracking.recordMatchedTxn(tpGl, tp.getTranType(), tp.getTranAmount());
            }
        }
    }

    private void markGroupAsPartialMatch(Collection<Transactions> coreGroup, Collection<Transactions> thirdPartyGroup) {
        Stream.concat(coreGroup.stream(), thirdPartyGroup.stream())
                .forEach(txn -> {
                    txn.setStatus(CONSTANTS.PARTIAL_MATCH);
                    txn.setDescription("Group amounts did not net off.");
                });
    }

    private boolean groupAmountsMatch(Collection<Transactions> coreGroup, Collection<Transactions> thirdPartyGroup, BigDecimal tolerance) {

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


    private MatchResult combineMatchResults(MatchResult matchResult1, MatchResult matchResult2) {
        MatchResult combined = new MatchResult();
        matchResult1.coreToThirdParty.forEach(combined.coreToThirdParty::putIfAbsent);
        matchResult1.matchedByRule.forEach(combined.matchedByRule::putIfAbsent);
        matchResult2.coreToThirdParty.forEach(combined.coreToThirdParty::putIfAbsent);
        matchResult2.matchedByRule.forEach(combined.matchedByRule::putIfAbsent);
        return combined;
    }

    protected void persistResults(ModuleType moduleType, Map<String, Transactions> coreTransactionsMap, Map<String, Transactions> thirdPartyTransactionsMap, MatchResult matchResult, List<Transactions> unmatchedCore, List<Transactions> unmatchedThirdParty, List<Transactions> chargesCore, List<Transactions> chargesThirdParty, List<Transactions> bridgeTransactions) {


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
                    if (coreTxn == null && thirdPartyTxn == null) {
                        log.warn("Matched pair has null transaction: core={}, thirdParty={}", coreKey, thirdPartyKey);
                        return Stream.empty();
                    }
                    return Stream.of(coreTxn, thirdPartyTxn).filter(Objects::nonNull);
                })
                .toList();

        log.info("Collected {} matched transactions", matchedTransactions.size());
        allTransactions.addAll(matchedTransactions);
        allTransactions.addAll(unmatchedCore);
        allTransactions.addAll(unmatchedThirdParty);
        allTransactions.addAll(chargesCore);
        allTransactions.addAll(chargesThirdParty);
        allTransactions.addAll(bridgeTransactions);

        log.info("Total transactions to persist: {}", allTransactions.size());
        reconProgressTracker.update(moduleType.getId(), "Saving reconciled transactions", 75);
        batchPersister.saveAllInBatches(allTransactions, BATCH_SIZE, moduleType.getId());
        long persistenceEndTime = System.currentTimeMillis();
        long duration = persistenceEndTime - persistenceStartTime;
        log.info("Results persisted in {} ms (~{} records/sec)",
                duration,
                (allTransactions.size() * 1000L) / Math.max(duration, 1));

        new ReconSuccess("Reconciliation completed successfully.", "RECON_SUCCESS");
    }

    private void buildMatchedTransaction(Transactions original, Date processingDate, Long sessionId) {
        setMatchedTransactionFields(original, processingDate, "MANY_TO_MANY_RRN_MATCH", null, sessionId);
    }

    private void buildMatchedTransactionOneToOne(Transactions original, Transactions corresponding,
                                                 String matchingRule, Date processingDate, Long sessionId) {
        setMatchedTransactionFields(original, processingDate, matchingRule, corresponding, sessionId);
    }


    private void setMatchedTransactionFields(Transactions original, Date processingDate,
                                             String matchingRule, Transactions corresponding, Long sessionId) {

        original.setMatchDate(processingDate);
        original.setMatchedOnSessionId(sessionId);
        original.setStatus(CONSTANTS.MATCH);
        original.setLastCheckedDate(processingDate);


        if (sessionId != null) {
            original.setLastCheckedSessionId(sessionId);
        }

        if (corresponding != null) {
            original.setCorrespondingRef(corresponding.getUniqueRef());
        }


        boolean isNewTransaction = original.getReconDate() != null && original.getReconDate().equals(processingDate);

        String desc;
        if (isNewTransaction) {
            desc = String.format("Matched via rule: %s | Original RRN: %s",
                    matchingRule, original.getRrn());
        } else {
            long daysToMatch = calculateDaysBetween(original.getReconDate(), processingDate);
            desc = String.format("Matched via rule: %s | Original RRN: %s | First seen: %s | Matched after %d day(s)",
                    matchingRule,
                    original.getRrn(),
                    original.getReconDate(),
                    daysToMatch);
        }
        original.setDescription(desc);
    }


    private long calculateDaysBetween(Date startDate, Date endDate) {
        if (startDate == null || endDate == null) {
            return 0;
        }

        long diffInMillis = endDate.getTime() - startDate.getTime();
        return diffInMillis / (1000 * 60 * 60 * 24);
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

    private void normalizeAmount(Transactions txn) {
        BigDecimal amt = txn.getTranAmount();
        if (txn.getTranType() == null || txn.getTranType().isEmpty()) {
            throw new ResourceValidationException("System is not configured to handle unknown TranTypes, must be either Cr of Dr");
        }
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

    public void createTransactionPreferenceTable(TransactionPreferenceRequestDTO transactionPreferenceRequestDTO) {
        if(transactionPreferenceRequestDTO.id()!=null){
            var tpf=transactionPrefenceRepository.findById(transactionPreferenceRequestDTO.id()).orElseThrow(()->new ResourceNotFoundException("Preference table not found"));
            tpf.setColumnPreference(TransactionPreferenceRequestDTO.getColumnPreferenceToEntity(transactionPreferenceRequestDTO.columnPreference()));
            tpf.setModuleTypeId(transactionPreferenceRequestDTO.moduleTypeId());
//             tpf.setEmail(transactionPreferenceRequestDTO.email());
            tpf.setStatusClassificationName(transactionPreferenceRequestDTO.statusClassificationName());
            transactionPrefenceRepository.save(tpf);

        }else {
            transactionPrefenceRepository.save(TransactionPreferenceRequestDTO.fromTPdtoToEntitity(transactionPreferenceRequestDTO));
        }
    }

    public Page<TransactionPreferenceRequestDTO> getPreferenceRecords(String email,Long moduleTypeId, String statusClassificationId, Long id, Pageable pageable) {
        Page<TransactionPreference> transactionPreference= transactionPrefenceRepository.search(email,moduleTypeId,statusClassificationId,id,pageable);
        return transactionPreference.map(TransactionPreferenceRequestDTO::fromEntitityToDTO);
    }

    public TransactionPreferenceRequestDTO getPreferenceByModuleIdAndStatusClassificationName(Long moduleTypeId, String statusClassificationName) {
        var tp= transactionPrefenceRepository.findByModuleTypeIdAndStatusClassificationName(moduleTypeId, statusClassificationName)
                .orElse(transactionPrefenceRepository
                        .findByModuleTypeIdAndStatusClassificationName(moduleTypeId,"All Records").orElse(null));
        return tp==null?null:TransactionPreferenceRequestDTO.fromEntitityToDTO(tp);
    }


    public static class MatchResult {
        public final Map<String, String> coreToThirdParty = new ConcurrentHashMap<>();
        public final Map<String, String> matchedByRule = new ConcurrentHashMap<>();
    }

    private String conditionChecker(Transactions core, Transactions thirdParty, List<MatchingRuleConfig> rules) {
        for (MatchingRuleConfig mrc: rules) {
            if (mrc.getMatchConditions() == null || mrc.getMatchConditions().isEmpty()) continue;
            String failureReason = conditionEvaluator.evaluate(core, thirdParty, mrc);
            if (failureReason != null) {
                return failureReason;
            }
        } return null;
    }

    private boolean expectsValue(Operator op) {
        return switch (op) {
            case EQUALS,
                 NOT_EQUALS,
                 CONTAINS,
                 NOT_CONTAINS,
                 MATCH_REGEX,
                 NOT_MATCH_REGEX -> true;
            default -> false;
        };
    }

    private boolean isNullOrBlank(Object value) {
        if (value == null) return true;
        return value.toString().trim().isEmpty();
    }


    private boolean evaluateMrcOperator(MatchingRuleConfig rule, Transactions coreTxn, Transactions thirdPartyTxn, Map<String, PairFinder> mrcIndexes) {
        Operator op = rule.getOperator();
        boolean isPlainContains = (op == Operator.CONTAINS || op == Operator.NOT_CONTAINS)
                && (rule.getValue() == null || rule.getValue().isBlank());

        if (isPlainContains) {
            PairFinder pf = mrcIndexes.get(mrcId(rule));
            if (pf != null) {
                Object coreValue = getFieldValue(coreTxn, rule.getSourceColumn());
                boolean contains = pf.candidates(coreTxn, coreValue).contains(thirdPartyTxn);
                return (op == Operator.CONTAINS) != contains;
            }
        }

        Object coreValue = getFieldValue(coreTxn, rule.getSourceColumn());
        Object thirdPartyValue = getFieldValue(thirdPartyTxn, rule.getDestinationColumn());
        return !applyOperator(op, coreValue, thirdPartyValue, rule.getValue(), rule.getPairGroup());
    }


    private String evaluateRules(Transactions coreTxn, Transactions thirdPartyTxn, List<MatchingRuleConfig> rules, GlMaintenance coreGl, Map<String, PairFinder> mrcIndexes) {
        for (MatchingRuleConfig rule : rules) {
            if (rule.getMatchConditions() != null && !rule.getMatchConditions().isEmpty()) {
                boolean hasActiveConditions = rule.getMatchConditions().stream().anyMatch(c -> Boolean.TRUE.equals(c.getStatus()));
                if (hasActiveConditions) {
                    String conditionNotMet = conditionEvaluator.evaluate(coreTxn, thirdPartyTxn, rule);
                    if (conditionNotMet != null) continue;
                }
            }

            Object coreValue = getFieldValue(coreTxn, rule.getSourceColumn());
            Object thirdPartyValue = getFieldValue(thirdPartyTxn, rule.getDestinationColumn());
            boolean isAmountColumn = helperMethods.isAmountColumn(rule.getSourceColumn()) && coreValue instanceof BigDecimal && thirdPartyValue instanceof BigDecimal;

            if (!isAmountColumn) {
                if (evaluateMrcOperator(rule, coreTxn, thirdPartyTxn, mrcIndexes)) {
                    return "RULE MISMATCH: Rule mismatch on field: " + rule.getSourceColumn();
                }
            }

            if (coreValue instanceof BigDecimal amount1 && thirdPartyValue instanceof BigDecimal amount2) {
                BigDecimal tolerance = (coreGl != null && coreGl.getTolerance() != null && coreGl.getTolerance().compareTo(BigDecimal.ZERO) > 0)
                        ? coreGl.getTolerance()
                        : (rule.getTolerance() != null ? rule.getTolerance() : BigDecimal.ZERO);
                BigDecimal diff = amount1.subtract(amount2).abs();
                if (diff.compareTo(tolerance) > 0) {
                    return "AMOUNT TOLERANCE EXCEEDED: Difference of " + diff + " exceeds tolerance of " + tolerance;
                }
            }
        }
        return null;
    }


    private Map<String, Map<String, Transactions>>buildAllRrnGroupMap(Map<String, Transactions> uniqueMap, List<Transactions> duplicates, TransactionPairIdentifier tpi, boolean isCoreSide) {

        String column = isCoreSide ? tpi.getSourceColumn() : tpi.getDestinationColumn();
        Map<String, Map<String, Transactions>> groupMap = new HashMap<>();

        for (Map.Entry<String, Transactions> entry : uniqueMap.entrySet()) {
            String dupKey = entry.getKey();
            Transactions txn = entry.getValue();
            Object raw = getFieldValue(txn, column);
            if (raw == null || raw.toString().isBlank()) {
                throw new ResourceValidationException("Ensure every transaction has a non-blank value in the configured TPI column.");
            }
            String groupKey = raw.toString().trim();
            groupMap.computeIfAbsent(groupKey, k -> new LinkedHashMap<>()).put(dupKey, txn);
        }

        for (Transactions txn : duplicates) {
            Object raw = getFieldValue(txn, column);
            if (raw == null || raw.toString().isBlank()) {
                throw new ResourceValidationException("Ensure every transaction has a non-blank value in the configured TPI column.");
            }
            String groupKey = raw.toString().trim();
            groupMap.computeIfAbsent(groupKey, k -> new LinkedHashMap<>()).put(groupKey + "_dup_" + txn.getId(), txn);
        }

        return groupMap;
    }

    private BigDecimal computeNetVariance(BigDecimal sourceCredits, BigDecimal sourceDebits, BigDecimal destCredits,BigDecimal destDebits, BigDecimal sourceClosingBalance, BigDecimal destClosingBalance) {
        BigDecimal projectedBalance = sourceClosingBalance.subtract(sourceCredits).add(sourceDebits);
        projectedBalance = projectedBalance.subtract(destDebits).add(destCredits);

        return destClosingBalance.subtract(projectedBalance).setScale(2, RoundingMode.HALF_UP);
    }


    private BigDecimal computeNetVariance2(BigDecimal sourceCredits, BigDecimal sourceDebits, BigDecimal destCredits,BigDecimal destDebits, BigDecimal sourceClosingBalance, BigDecimal destClosingBalance) {
        BigDecimal projectedBalance = sourceClosingBalance.add(sourceCredits).subtract(sourceDebits);
        projectedBalance = projectedBalance.add(destDebits).subtract(destCredits);

        return destClosingBalance.subtract(projectedBalance).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal computeNetVariance3(BigDecimal sourceCredits, BigDecimal sourceDebits, BigDecimal destCredits,BigDecimal destDebits, BigDecimal sourceClosingBalance, BigDecimal destClosingBalance) {
        BigDecimal projectedBalance = sourceClosingBalance.subtract(destCredits).add(destDebits);
        projectedBalance = projectedBalance.add(sourceDebits).subtract(sourceCredits);

        return destClosingBalance.subtract(projectedBalance).setScale(2, RoundingMode.HALF_UP);
    }

    private Map<String, PairFinder> buildIndexes(Map<String, Transactions> availableThirdParty, List<Transactions> allCoreTxns, List<TransactionPairIdentifier> tpis) {
        Map<String, PairFinder> output = new HashMap<>();
        for (TransactionPairIdentifier tpi : tpis) {
            boolean isPlainContains = (tpi.getOperator() == Operator.CONTAINS || tpi.getOperator() == Operator.NOT_CONTAINS)
                    && (tpi.getValue() == null || tpi.getValue().isBlank());
            if (!isPlainContains) continue;

            PairFinder pf = PairFinder.build(allCoreTxns.stream(), availableThirdParty.values(), c -> getFieldValue(c, tpi.getSourceColumn()), t -> getFieldValue(t, tpi.getDestinationColumn()));
            output.put(tpiId(tpi), pf);
        }
        return output;
    }

    private String mrcId(MatchingRuleConfig rule) {
        String src = rule.getSourceColumn() != null ? rule.getSourceColumn().toLowerCase() : "";
        String dst = rule.getDestinationColumn() != null ? rule.getDestinationColumn().toLowerCase() : "";
        String op  = rule.getOperator() != null ? rule.getOperator().name() : "";
        return src + "#" + dst + "#" + op;
    }

    private Map<String, PairFinder> buildMrcIndexes(List<Transactions> allCoreTxns, Map<String, Transactions> availableThirdParty, List<MatchingRuleConfig> rules) {
        Map<String, PairFinder> output = new HashMap<>();
        for (MatchingRuleConfig rule : rules) {
            boolean isPlainContains = (rule.getOperator() == Operator.CONTAINS || rule.getOperator() == Operator.NOT_CONTAINS)
                    && (rule.getValue() == null || rule.getValue().isBlank());
            if (!isPlainContains) continue;

            PairFinder pf = PairFinder.build(allCoreTxns.stream(), availableThirdParty.values(),
                    c -> getFieldValue(c, rule.getSourceColumn()),
                    t -> getFieldValue(t, rule.getDestinationColumn()));
            output.put(mrcId(rule), pf);
        }
        return output;
    }

    private ResponseEntity<EntityResponse<?>> buildDateMismatchResponse(Long moduleTypeId) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("status", "DATE_MISMATCH_ACTION_REQUIRED");
        details.put("moduleTypeId", moduleTypeId);
        details.put("actions", Map.of(
                "investigate", "Cancel and investigate.",
                "proceed", "Proceed either way."
        ));

        EntityResponse<Object> entityResponse = new EntityResponse<>();
        entityResponse.setMessage("Some transaction dates do not match the recon date. Do you wish to proceed regardless?");
        entityResponse.setStatusCode(202);
        entityResponse.setReconStatus(false);
        entityResponse.setEntity(details);

        return ResponseEntity.accepted().body(entityResponse);

    }

    @PreDestroy
    private void shutDateDecision() {
        dateDecisionScheduler.shutdown();
    }

    private void scheduleAutoCancel(Long moduleTypeId) {
        ScheduledFuture<?> future = dateDecisionScheduler.schedule(() -> {
            pendingAutoCancels.remove(moduleTypeId);
            PendingRecon pending = pendingReconStore.take(moduleTypeId);
            if (pending == null) {
                return;
            }
            try {
                cancelPending(pending, "Reconciliation auto-cancelled — no decision was received within " + TIMEOUT + " seconds.");
            } catch (Exception e) {
                log.error("Failed to auto-cancel pending reconciliation for module={}", moduleTypeId, e);
            }
        }, TIMEOUT, TimeUnit.SECONDS);

        pendingAutoCancels.put(moduleTypeId, future);
    }

    private void cancelScheduledAutoCancel(Long moduleTypeId) {
        ScheduledFuture<?> future = pendingAutoCancels.remove(moduleTypeId);
        if (future != null) {
            future.cancel(false);
        }
    }



}
