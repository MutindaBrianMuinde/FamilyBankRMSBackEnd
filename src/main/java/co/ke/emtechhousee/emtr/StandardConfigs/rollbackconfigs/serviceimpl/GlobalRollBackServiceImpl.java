package co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.serviceimpl;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatCoreRecordRepository;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatReconRecordRepository;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatTpRecordRepository;

import co.ke.emtechhousee.emtr.ReconEngine.models.NewOutstandingTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.OnboardingBatchRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.OutstandingTrackerRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.CreditAmortizationRollbackService;
import co.ke.emtechhousee.emtr.ReconEngine.services.variancelogic.VarianceTracking;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.repositories.SerialTrackerRepository;
import co.ke.emtechhousee.emtr.Settlements.IMTS.ImtSettlementService;
import co.ke.emtechhousee.emtr.Settlements.kra.KraService;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services.ModuleConfigService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO.GlobalRollbackResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.ProcessingStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.RequestStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.VerificationAction;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Repositories.GlobalRollbackRequestRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Repositories.GlobalRollbackRequestSpecification;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Services.GlobalRollbackRequestService;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.enums.RollBackType;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.VarianceCheck.Service.VarianceCalculationService;
import co.ke.emtechhousee.emtr.baseclass.BaseConfig;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import co.ke.emtechhousee.emtr.notificationengine.NotificationService;
import co.ke.emtechhousee.emtr.notificationengine.enums.ActionTypes;
import co.ke.emtechhousee.emtr.notificationengine.enums.EntityType;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import co.ke.emtechhousee.emtr.notificationengine.requests.CheckerRequest;
import co.ke.emtechhousee.emtr.notificationengine.requests.MakerRequest;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.CompletableFuture;

@RequiredArgsConstructor
@Service
@Slf4j
public class GlobalRollBackServiceImpl extends BaseConfig implements GlobalRollbackRequestService {
    private final GlobalRollbackRequestRepository globalRollbackRequestRepository;
    private final TransactionsRepository transactionsRepository;
    private final ReconMgtService reconMgtService;
    private final GLBalanceRepository glBalanceRepository;

    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleConfigService moduleConfigService;
    private final ModuleTypeRepo moduleTypeRepo;
    private final FloatTpRecordRepository floatTpRecordRepository;
    private final FloatCoreRecordRepository floatCoreRecordRepository;
    private final FloatReconRecordRepository floatReconRecordRepository;
    private final SettlementRepository settlementRepository;
    private final ImtSettlementService imtSettlementService;
    private final AuditTrailProvider auditTrailProvider;
    private final ModuleSessionRepository moduleSessionRepository;
    private final VarianceCalculationService varianceCalculationService;
    private final VarianceTracking outstandingVarianceTracking;
    private final NotificationService notificationService;
    private final KraService kraService;
    private final OnboardingBatchRepository onboardingBatchRepository;
    private final OutstandingTrackerRepository outstandingTrackerRepository;
    private final CreditAmortizationRollbackService creditAmortizationRollbackService;
    private final SerialTrackerRepository serialTrackerRepository;
    @Autowired
    private EntityManager em;
    @Transactional
    @Override
    public GlobalRollbackResponseDTO createRequest(CreateRollbackRequestDto dto, RollBackType rollBackType) {
        return switch (rollBackType) {
            case RECONCILIATION -> createRequestReconcilitionRollBack(dto);

            case SETTLEMENT -> createSettlementRollBackRequest(dto);


        };

    }


    @Override
    public GlobalRollbackRequest verifyRequest(VerifyRollbackRequestDto verifyRollbackRequestDto, RollBackType rollBackType) {
        return switch (rollBackType) {
            case RECONCILIATION -> verifyReconcilialitionRollBackRequest(verifyRollbackRequestDto);
            case SETTLEMENT -> verifySettlementRollBackRequest(verifyRollbackRequestDto);
        };

    }


    private GlobalRollbackResponseDTO createSettlementRollBackRequest(CreateRollbackRequestDto createRollbackRequestDto) {
        var moduleType = moduleConfigService.findModuleTypeById(createRollbackRequestDto.getModuleTypeId());

        var rollBackEntity = GlobalRollbackRequest.builder()
                .moduleType(moduleType)
                .reconDate(createRollbackRequestDto.getReconDate())
                .reason(createRollbackRequestDto.getReason())
                .requestedBy(getCurrentEmail())
                .createdAt(LocalDateTime.now())
                .requestStatus(RequestStatus.PENDING_APPROVAL)
                .processingStatus(ProcessingStatus.PENDING)
                .rollBackType(RollBackType.SETTLEMENT)
                .build();
        if (createRollbackRequestDto.getSessionId() != null) {
            rollBackEntity.setSessionId(createRollbackRequestDto.getSessionId());
        }
        globalRollbackRequestRepository.save(rollBackEntity);
        return GlobalRollbackResponseDTO.fromGlobalRollbackRequest(rollBackEntity, null);
    }

    @Transactional
    public GlobalRollbackRequest verifyReconcilialitionRollBackRequest(VerifyRollbackRequestDto verifyRollbackRequestDto) {


        GlobalRollbackRequest request = globalRollbackRequestRepository.findById(verifyRollbackRequestDto.getEntityId()).orElseThrow(() ->
                new ResourceNotFoundException("Roll back not found"));


        var moduleType = request.getModuleType();

        if (request.getRequestStatus() != RequestStatus.PENDING_APPROVAL) {
            throw new ResourceValidationException("Request can only be verified if it is in PENDING_APPROVAL status.");
        }
        if (verifyRollbackRequestDto.getAction() == VerificationAction.APPROVE) {
            processRequest(request, request.getReconDate());
            request.setRequestStatus(RequestStatus.APPROVED);
            request.setVerifiedAt(LocalDateTime.now());

        } else {
            request.setRequestStatus(RequestStatus.REJECTED);
            request.setProcessingStatus(ProcessingStatus.COMPLETED);
        }
        request.setVerifierRemarks(verifyRollbackRequestDto.getRemarks());
        var gr = globalRollbackRequestRepository.save(request);
        MakerRequest makerRequest = new MakerRequest();

        makerRequest.setChannel(NotificationChannel.IN_APP);


        makerRequest.setEntityId(request.getId().toString());
        makerRequest.setEntityType(EntityType.ROLLBACK);
        makerRequest.setInitiatedBy(request.getRequestedBy());

        makerRequest.setMakerName(request.getRequestedBy());
        makerRequest.setStatus(request.getRequestStatus().toString());
        makerRequest.setActionType("RECONCILIATION ROLLBACK");
        makerRequest.setEntityName(moduleType.getModuleName());
        makerRequest.setRemarks(request.getReason());
        makerRequest.setReviewedAt(LocalDateTime.now().toString());
//
        notificationService.notifyMaker(makerRequest);
        return gr;
    }

    public GlobalRollbackRequest verifySettlementRollBackRequest(VerifyRollbackRequestDto verifyRollbackRequestDto) {
        GlobalRollbackRequest requestRollBack = globalRollbackRequestRepository.findById(verifyRollbackRequestDto.getEntityId())
                .orElseThrow(() -> new ResourceNotFoundException("Global Rollback Request"));
        if (requestRollBack.getProcessingStatus() != ProcessingStatus.PENDING) {
            throw new ResourceValidationException("Request has already been processed or is in progress.");
        }
        var date = Date.from(
                requestRollBack.getReconDate()
                        .atStartOfDay(ZoneId.of("Africa/Nairobi"))
                        .toInstant());
        StringBuilder logBuilder = new StringBuilder();

        var moduleType = requestRollBack.getModuleType();

        if (verifyRollbackRequestDto.getAction() == VerificationAction.APPROVE) {
            if (requestRollBack.getSessionId() != null) {
                settlementRepository.deleteByModuleTypeAndSettlementDateAndSession_Id(requestRollBack.getModuleType(), date, requestRollBack.getSessionId());
            } else {
                settlementRepository.deleteByModuleTypeAndSettlementDate(requestRollBack.getModuleType(), date);
            }
            if (moduleType.getReconType() == ReconType.IMTS) {
                imtSettlementService.deleteDSSByModuleTypeAndSmntDate(moduleType, date);
            }
            performReconMgtDeletion(moduleType, date, logBuilder);

        }
        requestRollBack.setVerifiedAt(LocalDateTime.now());
        requestRollBack.setVerifiedBy(getCurrentEmail());
        requestRollBack.setVerifierRemarks(verifyRollbackRequestDto.getRemarks());
        requestRollBack.setProcessingStatus(ProcessingStatus.COMPLETED);
        requestRollBack.setRequestStatus(verifyRollbackRequestDto.getAction() == VerificationAction.APPROVE ? RequestStatus.APPROVED : RequestStatus.REJECTED);
        globalRollbackRequestRepository.save(requestRollBack);

        MakerRequest makerRequest = new MakerRequest();

        makerRequest.setChannel(NotificationChannel.IN_APP);
//        makerRequest.setPermissionName("APPROVE_ROLE");

        makerRequest.setEntityId(requestRollBack.getId().toString());
//        makerRequest.setEntityType(EntityType.ROLE);
        makerRequest.setInitiatedBy(requestRollBack.getRequestedBy());

        makerRequest.setMakerName(requestRollBack.getRequestedBy());
        makerRequest.setStatus(requestRollBack.getRequestStatus().toString());
        makerRequest.setActionType("SETTLEMENT ROLLBACK");
        makerRequest.setEntityName(moduleType.getModuleName());
        makerRequest.setRemarks(requestRollBack.getReason());
        makerRequest.setReviewedAt(LocalDateTime.now().toString());
        notificationService.notifyMaker(makerRequest);
        return null;
    }

    public GlobalRollbackResponseDTO createRequestReconcilitionRollBack(CreateRollbackRequestDto dto) {
        String logBuilder = "";
        try {

            var moduleType = moduleConfigService.findModuleTypeById(dto.getModuleTypeId());
            var glIds = moduleType.getGlMaintenances().stream().filter(GlMaintenance::getStatus).map(GlMaintenance::getId).toList();

            var rmgtLastSuccessful = reconMgtService.fetchLatestSuccessRmgtByModule(moduleType.getId(), dto.getSessionId());

//            log.warn("Last successful reconcilition status was {}", rmgtLastSuccessful.getSession().getSessionOrder());
            Date requestDate = java.sql.Date.valueOf(dto.getReconDate());

            if (dto.getSessionId() != null) {
                reconMgtService.findReconMgtByDateAndModuleTypeAndSessionId(requestDate, moduleType, dto.getSessionId());
                if(dto.getStartDate()!=null){
                    Date startDate = java.sql.Date.valueOf(dto.getStartDate());
                    reconMgtService.findReconMgtByDateAndModuleTypeAndSessionId(startDate, moduleType, dto.getSessionId());
                }
            } else {
                reconMgtService.findReconMgtByDateAndModuleType(requestDate, moduleType, ReconMgtStatus.COMPLETED);
                if(dto.getStartDate()!=null){
                    Date startDate = java.sql.Date.valueOf(dto.getStartDate());
                    reconMgtService.findReconMgtByDateAndModuleType(startDate, moduleType, ReconMgtStatus.COMPLETED);
                }
            }
            if (dto.getSessionId() != null) {
                globalRollbackRequestRepository.findByModuleTypeAndReconDateAndProcessingStatusAndSessionId(moduleType, dto.getReconDate(), ProcessingStatus.PENDING, dto.getSessionId())
                        .ifPresent(existingRollbackRequest -> {
                            throw new IllegalArgumentException(
                                    "Roll Back Already Exists and Is Pending Approval");
                        });

            } else {
                globalRollbackRequestRepository
                        .findByModuleTypeAndReconDateAndProcessingStatus(
                                moduleType,
                                dto.getReconDate(),
                                ProcessingStatus.PENDING
                        )
                        .ifPresent(existing -> {
                            throw new IllegalArgumentException(
                                    "Roll Back Already Exists and Is Pending Approval"
                            );
                        });
            }

            log.warn("recon date {} ::: rmgt Last succesful Date {}", requestDate, rmgtLastSuccessful.getReconDate());


            if (requestDate
                    .compareTo(rmgtLastSuccessful.getReconDate()) > 0) {

                logBuilder = "Roll back not allowed for date later than " + rmgtLastSuccessful.getReconDate();
                throw new IllegalArgumentException(logBuilder);
            } else if (requestDate.compareTo(rmgtLastSuccessful.getReconDate()) < 0) {
                logBuilder = "Roll back not allowed for date earlier than " + rmgtLastSuccessful.getReconDate();
                throw new IllegalArgumentException(logBuilder);

            }

            if (dto.getSessionId() != null) {

                var requestSession = moduleSessionRepository.findById(dto.getSessionId())
                        .orElseThrow(() -> new ResourceNotFoundException("Session not found"));


                Integer expectedSessionOrder = rmgtLastSuccessful.getSession().getSessionOrder();


                if (requestSession.getSessionOrder().compareTo(expectedSessionOrder) < 0) {
                    throw new ResourceValidationException("RollBack for " + requestSession.getSessionName() + " not allowed. Make sure you select the most recent session");
                }
            }
            log.warn("starting roll back ");

            GlobalRollbackRequest request = new GlobalRollbackRequest();
            request.setModuleType(moduleType);
            request.setRequestedBy(getCurrentEmail());
            for (Long glMaintanceId : glIds) {
                boolean glExists = glMaintenanceRepository.existsById(glMaintanceId);

                if (!glExists) {
                    logBuilder = "Cannot create rollback request. GL Maintenance Record with ID " + glIds + " does not exist.";
                    throw new ResourceNotFoundException(logBuilder);
                }

            }
            request.setReconDate(dto.getReconDate());
            request.setStartDate(dto.getStartDate());
            request.setReason(dto.getReason());

            request.setRequestStatus(RequestStatus.PENDING_APPROVAL);
            request.setProcessingStatus(ProcessingStatus.PENDING);
            request.setLastRollbackrequestDateModuleId(joinRbDateModuleId(LocalDate.now(), dto.getModuleTypeId().toString()));
            request.setRollBackType(RollBackType.RECONCILIATION);
            if (dto.getSessionId() != null) {
                request.setSessionId(dto.getSessionId());
            }
            var gr = globalRollbackRequestRepository.save(request);
            log.warn("saving request ");
            Hibernate.initialize(gr);
            logBuilder = "Rollback request initiated successfully for recon date "
                    + dto.getReconDate();
            auditTrailProvider.log(SYSTEM_MODULES.ROLLBACK, AuditEventType.INITIATE, AuditEventStatus.SUCCESS, Map.of("module id", request.getModuleType().getId(), "module name", request.getModuleType().getModuleName(), "message", logBuilder), "RECONCILIATION");

            CheckerRequest req = new CheckerRequest();
            req.setChannel(NotificationChannel.BOTH);
            req.setPermissionName("APPROVE_ROLLBACK");


            req.setModuleId(moduleType.getId());
            req.setEntityId(gr.getId().toString());
            req.setEntityType(EntityType.ROLLBACK);
            req.setInitiatedBy(gr.getRequestedBy());


            req.setMakerName(gr.getRequestedBy());
            req.setActionType(ActionTypes.APPROVE_ROLLBACK.toString());
            req.setEntityName(moduleType.getModuleName());
            req.setDescription("Rollback approval for " + request.getReconDate());
            req.setSubmittedAt(LocalDateTime.now().toString());
            req.setAppLink("/users/rollback/view/" + gr.getId());
            notificationService.notifyChecker(req);

            return GlobalRollbackResponseDTO.fromGlobalRollbackRequest(gr, null);
        } catch (Exception ex) {

            // FAILURE AUDIT
            auditTrailProvider.log(
                    SYSTEM_MODULES.ROLLBACK,
                    AuditEventType.INITIATE,
                    AuditEventStatus.FAILED,
                    Map.of(
                            "message", logBuilder.isBlank()
                                    ? ex.getMessage()
                                    : logBuilder
                    ),
                    "RECONCILIATION"
            );

            throw ex;
        }
    }

    @Override
    public Page<GlobalRollbackResponseDTO> getAllRequests(
            String searchTerm,
            RequestStatus requestStatus,
            LocalDate dateFrom,
            LocalDate dateTo,
            LocalDate reconDate,
            String requestedBy,
            String verifiedBy,
            LocalDate verifiedFrom,
            LocalDate verifiedTo,
            Pageable pageable) {

        Specification<GlobalRollbackRequest> spec =
                GlobalRollbackRequestSpecification.filter(
                        searchTerm == null ? null : searchTerm,
                        requestStatus == null ? null : requestStatus,
                        dateFrom == null ? null : dateFrom.atStartOfDay(),
                        dateTo == null ? null : dateTo.atTime(23, 59, 59),
                        reconDate == null ? null : reconDate.atStartOfDay(),
                        reconDate == null ? null : reconDate.atTime(23, 59, 59),
                        requestedBy,
                        verifiedBy,
                        verifiedFrom == null ? null : verifiedFrom.atStartOfDay(),
                        verifiedTo == null ? null : verifiedTo.atTime(23, 59, 59)
                );

        Page<GlobalRollbackRequest> page =
                globalRollbackRequestRepository.findAll(spec, pageable);

        return page.map(gr -> {

            List<String> glNames = glMaintenanceRepository
                    .findAllById(
                            gr.getModuleType().getGlMaintenances()
                                    .stream()
                                    .map(GlMaintenance::getId)
                                    .toList()
                    )
                    .stream()
                    .map(GlMaintenance::getGlName)
                    .toList();

            return GlobalRollbackResponseDTO
                    .fromGlobalRollbackRequest(gr, glNames);
        });
    }

    @Override
    public GlobalRollbackResponseDTO getRequestById(Long id) {
        var request = globalRollbackRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Roll back not found"));
        var glNames = request.getModuleType().getGlMaintenances().stream().map(GlMaintenance::getGlName).toList();
        return GlobalRollbackResponseDTO.fromGlobalRollbackRequest(request, glNames);
    }


    //    @Transactional
    private GlobalRollbackRequest processRequest(GlobalRollbackRequest request, LocalDate lastRollBackDate) {
//        GlobalRollbackRequest request = globalRollbackRequestRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Global Rollback Request"));


        if (request.getProcessingStatus() != ProcessingStatus.PENDING) {
            throw new ResourceValidationException("Request has already been processed or is in progress.");
        }
        StringBuilder logBuilder = new StringBuilder();
        try{
        if(request.getStartDate()!=null){
            List<LocalDate> listReconDate = request.getStartDate()
                    .datesUntil(request.getReconDate().plusDays(1))
                    .sorted(Comparator.reverseOrder())
                    .toList();
            log.warn("list of dates to rollback {}",listReconDate);
            for (LocalDate reconDate:listReconDate){
                actualizeRollBack(request,reconDate,lastRollBackDate,logBuilder);

            }

        }else {
            actualizeRollBack(request,request.getReconDate(),lastRollBackDate,logBuilder);
        }

            // --- Finalize ---
            request.setProcessingStatus(ProcessingStatus.COMPLETED);
//            request.setProcessingLog(logBuilder.toString());
            auditTrailProvider.log(SYSTEM_MODULES.ROLLBACK, AuditEventType.CREATE, AuditEventStatus.SUCCESS, Map.of("module id", request.getModuleType().getId(), "module name", request.getModuleType().getModuleName(), "message", logBuilder.toString()), "RECONCILIATION");

            log.info("Rollback request {} completed successfully.", request.getId());
            request.setLastRollBackDate(lastRollBackDate);

        } catch (Exception e) {
            log.error("Error processing rollback request {}: {}", request.getId(), e.getMessage());
            request.setProcessingStatus(ProcessingStatus.FAILED);
//            logBuilder.append("ERROR: ").append(e.getMessage());
            auditTrailProvider.log(SYSTEM_MODULES.ROLLBACK, AuditEventType.CREATE, AuditEventStatus.FAILED, Map.of("module id", request.getModuleType().getId() == null ? "null" : request.getModuleType().getId(), "module name", request.getModuleType().getModuleName() == null ? "null" : request.getModuleType().getModuleName(), "message", e.getMessage()), "RECONCILIATION");
            request.setProcessingLog(logBuilder.toString());
            throw e;
        }


        return globalRollbackRequestRepository.save(request);
    }


private void actualizeRollBack(GlobalRollbackRequest request,LocalDate reconDate, LocalDate lastRollBackDate,StringBuilder logBuilder){
    Date targetDate = Date.from(reconDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
    boolean creditAmortizationEnabled = Boolean.TRUE.equals(request.getModuleType().getCreditAmortizationEnabled());
    for (Long glMaintenanceId : request.getModuleType().getGlMaintenances().stream().filter(GlMaintenance::getStatus).map(GlMaintenance::getId).toList()) {
        GlMaintenance glInfo = glMaintenanceRepository.findById(glMaintenanceId).orElseThrow(() -> new ResourceNotFoundException("GlMaintenance Record not found."));


        // --- Start Processing ---
        request.setProcessingStatus(ProcessingStatus.IN_PROGRESS);
        request.setProcessedAt(LocalDateTime.now());
        globalRollbackRequestRepository.save(request);
        log.info("Rollback request {} is now IN_PROGRESS.", request.getId());

        if (request.getSessionId() != null) {
            if (creditAmortizationEnabled) {
                creditAmortizationRollbackService.reverseMovements(glInfo, targetDate, request.getSessionId(), logBuilder);
            }
            performTransactionDeletionBySession(glInfo, targetDate, request.getSessionId(), logBuilder, request.getModuleType().getId());
            performGlBalanceDeletion(glInfo.getId(), targetDate, request.getSessionId(), logBuilder);
            outstandingVarianceTracking.deleteVarTrackByGlMaintenceAndReconDate(glInfo, targetDate);

        } else {
            if (creditAmortizationEnabled) {
                creditAmortizationRollbackService.reverseMovements(glInfo, targetDate, null, logBuilder);
            }
            performTransactionDeletion(glInfo, targetDate, logBuilder, request.getModuleType().getId());
            performGlBalanceDeletion(glInfo.getId(), targetDate, logBuilder);
            if (request.getModuleType().getHasVarianceCheck()) {
                performVarianceCalcutionDeletion(glInfo, reconDate);
            }
            outstandingVarianceTracking.deleteVarTrackByGlMaintenceAndReconDate(glInfo, targetDate);
            if (glInfo.getModuleType().getReconType() == ReconType.UTILITIES) {
                kraService.deleteKraFromDate(targetDate, glMaintenanceId);
            }
        }

        if(request.getModuleType().getHasBridgeFile()) {
            updateBridgeLastFlagged(getBridgeFlaggedToday(glInfo,toLocalDate(targetDate)));
        }

        if (glInfo.getModuleType().getReconType() == ReconType.FLOAT) {
            performFloatTpDeletion(glInfo.getModuleType().getId(), targetDate, logBuilder);
            performFloatCoreDeletion(glInfo.getModuleType().getId(), targetDate, logBuilder);
            performFloatReconRecordDeletion(glInfo.getModuleType().getId(), targetDate, logBuilder);
        }
    }
    if (request.getSessionId() != null) {
        serialTrackerRepository.deleteByModuleType_IdAndReconDateGreaterThanEqualAndSession_Id(
                request.getModuleType().getId(), targetDate, request.getSessionId());
    } else {
        serialTrackerRepository.deleteByModuleType_IdAndReconDateGreaterThanEqual(
                request.getModuleType().getId(), targetDate);
    }
    if (request.getSessionId() == null) {
        LocalDate previousDate = reconDate.minusDays(1);
        int deletedTrackers = outstandingTrackerRepository.deleteTrackersFirstSeenOnOrAfterModuleRollback(
                request.getModuleType().getId(), reconDate);
        int adjustedTrackers = outstandingTrackerRepository.resetLastSeenDateAfterModuleRollback(
                request.getModuleType().getId(), reconDate, previousDate);
        log.info("After rolling back module {} for {}, deleted {} new tracker rows and reset {} last-seen dates to {}",
                request.getModuleType().getId(), reconDate, deletedTrackers, adjustedTrackers, previousDate);
    }
    if (request.getSessionId() != null) {
        performReconMgtDeletion(
                request.getModuleType(),
                targetDate,
                request.getSessionId(),
                logBuilder);
    } else {
        performReconMgtDeletion(
                request.getModuleType(),
                targetDate,
                logBuilder);
    }
}
    private void performVarianceCalcutionDeletion(GlMaintenance glInfo, LocalDate targetDate) {
        varianceCalculationService.performVarianceCalculationDeletion(glInfo, targetDate);

    }

    @Override
    public GlobalRollbackResponseDTO updateRequest(Long glMaintanceId, CreateRollbackRequestDto dto) {
        GlobalRollbackRequest request = globalRollbackRequestRepository.findById(glMaintanceId).orElseThrow(() -> new ResourceNotFoundException("Roll back not found"));
        var moduleType = moduleConfigService.findModuleTypeById(dto.getModuleTypeId());
        var glIds = moduleType.getGlMaintenances().stream().map(GlMaintenance::getId).toList();
        if (request.getRequestStatus() != RequestStatus.PENDING_APPROVAL) {
            throw new ResourceValidationException("Request can only be updated if it is in PENDING_APPROVAL status.");
        }
        request.setReason(dto.getReason());
        request.setModuleType(moduleType);
        request.setSessionId(dto.getSessionId());

        return GlobalRollbackResponseDTO.fromGlobalRollbackRequest(globalRollbackRequestRepository.save(request), null);
    }

    public Optional<GlobalRollbackRequest> getRequestByModuleTypeAndStatus(ModuleType moduleType, ProcessingStatus processingStatus) {
        return globalRollbackRequestRepository.findByModuleTypeAndProcessingStatus(moduleType, processingStatus);
    }

    @Override
    public Optional<GlobalRollbackRequest> getRequestByModuleTypeAndStatuses(
            ModuleType moduleType,
            Collection<ProcessingStatus> processingStatuses
    ) {
        return globalRollbackRequestRepository.findFirstByModuleTypeAndProcessingStatusIn(moduleType, processingStatuses);
    }

    private void performTransactionDeletion(GlMaintenance glMaintance, Date targetDate, StringBuilder logBuilder, Long moduleId) {
        var zoneId = ZoneId.systemDefault();
        Date startOfDay = Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atStartOfDay(zoneId).toInstant());

        int batchSize = 100_000;
        int deletedCount;
        do {
            deletedCount = transactionsRepository.deleteBatchByGlMaintenanceIdAndReconDateInBatch(
                    glMaintance.getId(), startOfDay, batchSize);
            log.info("Deleted batch of {} records for GL Number: {}", deletedCount, glMaintance.getGlNumber());
        } while (deletedCount == batchSize);

        var rmgt = reconMgtService.fetchSecondLatestSuccessRmgtByModule(moduleId, null);

        java.util.Date previousDate = new java.util.Date(rmgt.getReconDate().getTime());
        log.warn("previouse Date  {} and clas {}", previousDate, previousDate.getClass());

        int pageNumber = 0;

        Slice<Transactions> page;
        do {
            Pageable pageable = PageRequest.of(0, batchSize);
            page = transactionsRepository.findByGlMaintenanceAndLastCheckedDateGreaterThanEqual(
                    glMaintance, targetDate, pageable);

            List<Transactions> batch = page.getContent();
            updateTransactionStatuses(batch, previousDate, targetDate, null, moduleId);
            transactionsRepository.saveAll(batch);
            log.info("Updated batch {} for GL Number: {}", pageNumber + 1, glMaintance.getGlNumber());

            pageNumber++;
        } while (page.hasContent());


        reconMgtService.recomputeGlAnalytics(moduleId, glMaintance.getId(), previousDate, null);

        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL Number: %s and Date: %s.%n",
                glMaintance.getGlNumber(), targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);

        var rmgtEarliestSucceful = reconMgtService.fetcharliestSuccessRmgtByModule(glMaintance.getModuleType().getId());

        if (rmgtEarliestSucceful.getReconDate().equals(targetDate)) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(() -> {
                        log.warn("Started deleting onboarded exception");
                        try {
                            transactionsRepository.deleteAllByGlMaintenance_Id(glMaintance.getId());
                            onboardingBatchRepository.deleteByGlMaintenanceId(glMaintance.getId());
                        } catch (Exception e) {
                            log.error("Error deleting onboarded exception", e);
                        }
                        log.warn("Finished deleting onboarded exception");
                    });
                }
            });
        }

    }


    private void performTransactionDeletionBySession(GlMaintenance glMaintance, Date targetDate, Long sessionId, StringBuilder logBuilder, Long moduleId) {
        log.warn("sessionId {}    reconDate {}", sessionId, targetDate);
        var zoneId = ZoneId.systemDefault();
        Date startOfDay = Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atStartOfDay(zoneId).toInstant());
        var rmgtEarliestSucceful = reconMgtService.fetcharliestSuccessRmgtByModule(glMaintance.getModuleType().getId());

        int batchSize = 100_000;
        int deletedCount;
        do {
            deletedCount = transactionsRepository.deleteBatchByGlMaintenanceIdAndReconDateAndSessionId(
                    glMaintance.getId(), startOfDay, sessionId, batchSize);
            log.info("Deleted batch of {} records for GL Number: {} and Session: {}", deletedCount, glMaintance.getGlNumber(), sessionId);
        } while (deletedCount == batchSize);

        var rmgt = reconMgtService.fetchSecondLatestSuccessRmgtByModule(moduleId, sessionId);

        java.util.Date previousDate = new java.util.Date(rmgt.getReconDate().getTime());

        log.warn("previouse Date  {} and clas {}", previousDate, previousDate.getClass());

        int pageNumber = 0;
        Page<Transactions> page;
        do {
            Pageable pageable = PageRequest.of(0, batchSize);
            page = transactionsRepository.findByGlMaintenanceAndLastCheckedDateGreaterThanEqualAndLastCheckedSessionId(
                    glMaintance, targetDate, sessionId, pageable);

            List<Transactions> batch = page.getContent();
            log.warn("Updating transaction status");
            updateTransactionStatuses(batch, previousDate, targetDate, sessionId,moduleId);

            transactionsRepository.saveAll(batch);
            log.info("Updated batch {} of {} transactions for GL Number: {} and Session: {}",
                    pageNumber + 1, page.getTotalPages(), glMaintance.getGlNumber(), sessionId);

            pageNumber++;
        } while (page.hasContent());

        reconMgtService.recomputeGlAnalytics(moduleId, glMaintance.getId(), previousDate, sessionId);

        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL Number: %s, Session: %s and Date: %s.%n",
                glMaintance.getGlNumber(), sessionId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
        if (rmgtEarliestSucceful.getReconDate().equals(targetDate)) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(() -> {
                        log.warn("Started deleting onboarded exception");
                        try {
                            transactionsRepository.deleteAllByGlMaintenance_Id(glMaintance.getId());
                            onboardingBatchRepository.deleteByGlMaintenanceId(glMaintance.getId());
                        } catch (Exception e) {
                            log.error("Error deleting onboarded exception", e);
                        }
                        log.warn("Finished deleting onboarded exception");
                    });
                }
            });
        }

    }


    private void updateTransactionStatuses(List<Transactions> transactions, Date previousDate, Date targetDate, Long sessionId, Long moduleId) {
        LocalDate targetLocalDate = toLocalDate(targetDate);
        long tStart = System.currentTimeMillis();


        Integer currentSessionOrder=null;

        Integer maxModuleSession=null;


        Long maxModuleSessionId=null;

        ModuleSession currentModuleSession=null;

        if (sessionId != null) {
             maxModuleSession = moduleSessionRepository.findByModuleType_Id(moduleId).stream()
                    .max(Comparator.comparingLong(ModuleSession::getSessionOrder)).orElseThrow(()->new ResourceNotFoundException("Module session not found")).getSessionOrder();


            maxModuleSessionId = moduleSessionRepository.findByModuleType_Id(moduleId).stream()
                    .max(Comparator.comparingLong(ModuleSession::getSessionOrder)).orElseThrow(()->new ResourceNotFoundException("Module session not found")).getId();
            log.warn("max session order is {}",maxModuleSession);
            log.warn("max module session id is {}",maxModuleSessionId);
//            currentModuleSession  = moduleSessionRepository.findByModuleType_IdAndSessionOrder(moduleId, currentSessionId.intValue());
            currentModuleSession  = moduleSessionRepository.findById(sessionId).orElseThrow(()->new ResourceNotFoundException("Module session not found")    );

            currentSessionOrder=currentModuleSession.getSessionOrder();
            log.warn("current session order {}",currentSessionOrder);
        }

        for (Transactions transaction : transactions) {
            long tTxn = System.currentTimeMillis();
            String statusBeforeRollback = transaction.getStatus();

            if (sessionId == null || currentSessionOrder == 1) {
                transaction.setLastCheckedDate(previousDate);

            }
            resetMatchDateIfMatched(transaction);
//            transaction.setLastCheckedDate(previousDate);
            if (transaction.getOutstandingTrackers() == null) continue;

            if (transaction.getSession() != null) {
                if (transaction.getStatus().equals("Match")) {
                    transaction.setMatchedOnSessionId(null);
                }

                assert currentModuleSession != null;
                handleSessionAwareTransaction(transaction, previousDate, targetLocalDate,sessionId,currentModuleSession,maxModuleSessionId);
            } else {
                handleNoSessionTransaction(transaction, previousDate, targetLocalDate);
            }

            if (!Objects.equals(statusBeforeRollback, transaction.getStatus())) {
                clearManualMatchMetadata(transaction);
            }
        }
    }

    private void clearManualMatchMetadata(Transactions transaction) {
        transaction.setManualMatchStatus(null);
        transaction.setManualMatchAction(null);
        transaction.setManualMatchReason(null);
        transaction.setManualMatchRequestedBy(null);
        transaction.setManualMatchReviewedBy(null);
        transaction.setManualMatchBatchId(null);
        transaction.setCorrespondingManualMatchTransactionId(null);
        transaction.setManualMatchRequestedAt(null);
        transaction.setManualMatchReconDate(null);
        transaction.setManualMatchReviewedAt(null);
    }

    private LocalDate toLocalDate(Date date) {
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }


    // to change this to accomodate new changes from transactios outstanding tracker table
    private LocalDate trackerLocalDate(NewOutstandingTracker ot) {
        return ((java.sql.Date) ot.getLastSeenDate()).toLocalDate();
    }

    private void resetMatchDateIfMatched(Transactions transaction) {
        if ("Match".equals(transaction.getStatus())) {
            transaction.setMatchDate(null);
        }
    }

    private Set<Transactions> getBridgeFlaggedToday(GlMaintenance glMaintenance,LocalDate targetDate) {
        return new HashSet<>(transactionsRepository
                .findAllByGlMaintenanceAndLastFlaggedGreaterThanEqual(glMaintenance, targetDate));
    }

    private void updateBridgeLastFlagged(Set<Transactions> transaction) {
        transaction.parallelStream().forEach(bridge -> {
            bridge.setBridgeUsedFlag(null);
            bridge.setLastFlagged(null);
        });

    }

    // Session-aware

    private void handleSessionAwareTransaction(Transactions transaction, Date previousDate, LocalDate targetLocalDate, Long currentSessionId,ModuleSession moduleSession,Long maxModuleSession) {

        int sessionOrder = moduleSession.getSessionOrder();
//        log.warn("Current session order :: {} ", sessionOrder);
        String previousStatus = sessionOrder == 1
                ? resolveStatusFromPreviousDate(transaction, previousDate,maxModuleSession)
                : resolveStatusFromPreviousSession(transaction, targetLocalDate,moduleSession);
//        log.warn("Session-aware | txnId={} | currentTrackers={} | resolvedPreviousStatus={}",
//                transaction.getId(), transaction.getOutstandingTrackers(), previousStatus);

        if (previousStatus != null) {
            transaction.setStatus(previousStatus);
        }

        removeTrackerEntry(transaction, targetLocalDate, currentSessionId);
    }

    private String resolveStatusFromPreviousDate(Transactions transaction, Date previousDate,Long maxModuleSession) {
//        log.warn(" current outstanding variance tracker  {}", transaction.getOutstandingTrackers());
//        log.warn("transaction {} previouse local date {}", transaction.getId(), previousLocalDate);
        LocalDate previousLocalDate = toLocalDate(previousDate);


//        var prevOutstandingTracker = transaction.getOutstandingTrackers().stream()
//                .filter(ot -> previousLocalDate.equals(((java.sql.Date) ot.getLastSeenDate()).toLocalDate()))
//                .max(Comparator.comparingLong(NewOutstandingTracker::getLastSeenSessionId));

        var prevOutstandingTracker = transaction.getOutstandingTrackers().stream()
                .max(Comparator.comparing(NewOutstandingTracker::getLastSeenDate))
                .stream().max(Comparator.comparingLong(NewOutstandingTracker::getLastSeenSessionId))
                .stream().findFirst();

        prevOutstandingTracker.ifPresent(
                outstandingTracker -> {




                    outstandingTracker.setLastSeenSessionId(maxModuleSession);
                    outstandingTracker.setLastSeenDate(previousDate);
                    outstandingTracker.setCounter(outstandingTracker.getCounter()-1);
                    transaction.setLastCheckedSessionId(maxModuleSession);



                });
        return prevOutstandingTracker
                .map(NewOutstandingTracker::getStatus)
                .orElse(null);
    }

    private String resolveStatusFromPreviousSession(Transactions transaction, LocalDate targetLocalDate, ModuleSession moduleSession) {
        var previousOuTracker = transaction.getOutstandingTrackers().stream()
                .max(Comparator.comparing(NewOutstandingTracker::getLastSeenDate))
                .stream().max(Comparator.comparingLong(NewOutstandingTracker::getLastSeenSessionId))
                .stream().findFirst();


        previousOuTracker.ifPresent(ot -> {
            var lastseenSetSId = ot.getLastSeenSessionId();
            ot.setLastSeenSessionId(lastseenSetSId);
            ot.setCounter(ot.getCounter() - 1);
            transaction.setLastCheckedSessionId(moduleSession.getSessionOrder().longValue()-1);

        });


        return previousOuTracker
                .map(NewOutstandingTracker::getStatus)
                .orElse(null);
    }

    private void handleNoSessionTransaction(Transactions transaction, Date previousDate, LocalDate targetLocalDate) {
        LocalDate previousLocalDate = toLocalDate(previousDate);

        Optional<NewOutstandingTracker> previousTracker = findTrackerForDate(transaction, previousLocalDate);


        previousTracker.map(NewOutstandingTracker::getStatus).ifPresent(transaction::setStatus);

        removeTrackerEntry(transaction, targetLocalDate, null);
    }

    private Optional<NewOutstandingTracker> findTrackerForDate(Transactions transaction, LocalDate date) {
        return transaction.getOutstandingTrackers().stream()
                .filter(ot -> date.equals(trackerLocalDate(ot)))
                .findFirst();
    }



    private void removeTrackerEntry(Transactions transaction, LocalDate targetLocalDate, Long sessionId) {
        List<NewOutstandingTracker> toRemove = transaction.getOutstandingTrackers().stream()
                .filter(ot -> ((java.sql.Date) ot.getFirstSeenDate()).toLocalDate().equals(targetLocalDate))
                .filter(ot -> sessionId == null || sessionId.equals(ot.getFirstSeenSessionId()))
                .toList();

        if (toRemove.isEmpty()) return;

        transaction.getOutstandingTrackers().removeAll(toRemove);
    }
    /// ////////

    private void performReconMgtDeletion(ModuleType moduleType, Date targetDate, StringBuilder logBuilder) {


        reconMgtService.deleteByModuleTypeId(moduleType, targetDate, ReconMgtStatus.COMPLETED);
        String logMsg = String.format("SUCCESS: Deleted from 'recon_mgt' for GL_NUM: %s and Date: %s.%n",
                moduleType.getModuleName(), targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }


    private void performReconMgtDeletion(ModuleType moduleType, Date targetDate, Long sessionId, StringBuilder logBuilder) {


        reconMgtService.deleteByModuleTypeIdReconDateAndSessionId(moduleType, targetDate, sessionId);
        String logMsg = String.format("SUCCESS: Deleted from 'recon_mgt' for GL_NUM: %s and Date: %s.%n",
                moduleType.getModuleName(), targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performGlBalanceDeletion(Long glId, Date targetDate, StringBuilder logBuilder) {
        glBalanceRepository.deleteByGlMaintenance_IdAndReconDateGreaterThanEqual(glId, targetDate);

        String logMsg = String.format("SUCCESS: Deleted from 'gl_balance' for GL_ACC: %s and Date: %s.%n",
                glId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performGlBalanceDeletion(Long glId, Date targetDate, Long sessionId, StringBuilder logBuilder) {
        glBalanceRepository.deleteByGlMaintenance_IdAndReconDateGreaterThanEqualAndSession_Id(
                glId, targetDate, sessionId);

        String logMsg = String.format("SUCCESS: Deleted from 'gl_balance' for GL_ACC: %s and Date: %s.%n",
                glId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performFloatTpDeletion(Long moduleTypeId, Date targetDate, StringBuilder logBuilder) {
        floatTpRecordRepository.deleteByModuleType_IdAndReconDateGreaterThanEqual(moduleTypeId, targetDate);
        String logMsg = String.format("SUCCESS: Deleted from 'float_tp_record' for module_type_id: %s and Date: %s.%n",
                moduleTypeId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performFloatCoreDeletion(Long moduleTypeId, Date targetDate, StringBuilder logBuilder) {
        floatCoreRecordRepository.deleteByModuleType_IdAndReconDateGreaterThanEqual(moduleTypeId, targetDate);
        String logMsg = String.format("SUCCESS: Deleted from 'float_core_record' for module_type_id: %s and Date: %s.%n",
                moduleTypeId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performFloatReconRecordDeletion(Long moduleTypeId, Date targetDate, StringBuilder logBuilder) {
        floatReconRecordRepository.deleteByModuleType_IdAndReconDateGreaterThanEqual(moduleTypeId, targetDate);
        String logMsg = String.format("SUCCESS: Deleted from 'float_recon_record' for module_type_id: %s and Date: %s.%n",
                moduleTypeId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    /**
     * Custom Float Rollback method for date range deletion.
     * Deletes records from:
     * - float_core_record
     * - float_tp_record
     * - float_recon_record
     * - gl_recon_mgt
     * - recon_mgt
     *
     * @param moduleTypeId the module type ID
     * @param startDate    start date of the range (inclusive)
     * @param endDate      end date of the range (inclusive)
     * @param logBuilder   log builder for tracking operations
     */
    public void performFloatRollbackDateRange(Long moduleTypeId, Date startDate, Date endDate, StringBuilder logBuilder) {
        log.info("[FloatRollback] Starting date range rollback for moduleTypeId={} from {} to {}", 
                moduleTypeId, startDate, endDate);

        // Delete float_tp_record
        floatTpRecordRepository.deleteByModuleType_IdAndReconDateBetween(moduleTypeId, startDate, endDate);
        String tpLogMsg = String.format("SUCCESS: Deleted from 'float_tp_record' for module_type_id: %s from %s to %s.%n",
                moduleTypeId, startDate, endDate);
        log.info(tpLogMsg);
        logBuilder.append(tpLogMsg);

        // Delete float_core_record
        floatCoreRecordRepository.deleteByModuleType_IdAndReconDateBetween(moduleTypeId, startDate, endDate);
        String coreLogMsg = String.format("SUCCESS: Deleted from 'float_core_record' for module_type_id: %s from %s to %s.%n",
                moduleTypeId, startDate, endDate);
        log.info(coreLogMsg);
        logBuilder.append(coreLogMsg);

        // Delete float_recon_record (summary)
        floatReconRecordRepository.deleteByModuleType_IdAndReconDateBetween(moduleTypeId, startDate, endDate);
        String reconLogMsg = String.format("SUCCESS: Deleted from 'float_recon_record' for module_type_id: %s from %s to %s.%n",
                moduleTypeId, startDate, endDate);
        log.info(reconLogMsg);
        logBuilder.append(reconLogMsg);

        log.info("[FloatRollback] Completed date range rollback for moduleTypeId={}", moduleTypeId);
    }

    /**
     * Custom Float Rollback method for single date deletion.
     * Deletes records from:
     * - float_core_record
     * - float_tp_record
     * - float_recon_record
     * - gl_recon_mgt
     * - recon_mgt
     *
     * @param moduleTypeId the module type ID
     * @param targetDate   the target recon date
     * @param logBuilder   log builder for tracking operations
     */
    public void performFloatRollbackSingleDate(Long moduleTypeId, Date targetDate, StringBuilder logBuilder) {
        log.info("[FloatRollback] Starting single date rollback for moduleTypeId={} on date {}", 
                moduleTypeId, targetDate);

        // Delete float_tp_record
        performFloatTpDeletion(moduleTypeId, targetDate, logBuilder);

        // Delete float_core_record
        performFloatCoreDeletion(moduleTypeId, targetDate, logBuilder);

        // Delete float_recon_record (summary)
        performFloatReconRecordDeletion(moduleTypeId, targetDate, logBuilder);

        log.info("[FloatRollback] Completed single date rollback for moduleTypeId={}", moduleTypeId);
    }

    private String joinRbDateModuleId(LocalDate rollbackRequestDate, String moduleId) {
        return String.join(",", rollbackRequestDate.toString(), moduleId);
    }

    private String[] splitRbDateModuleId(String value) {
        return value.split(",");
    }

}

