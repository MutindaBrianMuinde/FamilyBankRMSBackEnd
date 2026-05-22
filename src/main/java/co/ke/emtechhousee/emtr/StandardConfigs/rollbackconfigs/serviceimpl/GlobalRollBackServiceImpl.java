package co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.serviceimpl;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatCoreRecordRepository;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatTpRecordRepository;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.OutstandingTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.Settlements.IMTS.ImtSettlementService;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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
    private final SettlementRepository settlementRepository;
    private final VarianceCalculationService varianceCalculationService;
    private final ImtSettlementService imtSettlementService;
    private final AuditTrailProvider auditTrailProvider;


    @Transactional
    @Override
    public GlobalRollbackResponseDTO createRequest(CreateRollbackRequestDto dto, RollBackType rollBackType) {
        return switch (rollBackType) {
            case RECONCILIATION -> createRequestReconcilitionRollBack(dto);

            case SETTLEMENT -> createSettlementRollBackRequest(dto);


        };

    }

    @Transactional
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
        moduleType.setLastRollBackDate(request.getReconDate());
        moduleTypeRepo.save(moduleType);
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
        var moduleType = requestRollBack.getModuleType();

        if (verifyRollbackRequestDto.getAction() == VerificationAction.APPROVE) {
            if (requestRollBack.getSessionId() != null) {
                settlementRepository.deleteByModuleTypeAndSettlementDateAndSession_Id(requestRollBack.getModuleType(), date, requestRollBack.getSessionId());
            } else {
                settlementRepository.deleteByModuleTypeAndSettlementDate(requestRollBack.getModuleType(), date);
            }
            if(moduleType.getReconType()==ReconType.IMTS){
             imtSettlementService.deleteDSSByModuleTypeAndSmntDate(moduleType,date);
            }
        }
        requestRollBack.setVerifiedAt(LocalDateTime.now());
        requestRollBack.setVerifiedBy(getCurrentEmail());
        requestRollBack.setVerifierRemarks(verifyRollbackRequestDto.getRemarks());
        requestRollBack.setProcessingStatus(ProcessingStatus.COMPLETED);
        requestRollBack.setRequestStatus(verifyRollbackRequestDto.getAction() == VerificationAction.APPROVE ? RequestStatus.APPROVED : RequestStatus.REJECTED);
        globalRollbackRequestRepository.save(requestRollBack);
        return null;
    }

    public GlobalRollbackResponseDTO createRequestReconcilitionRollBack(CreateRollbackRequestDto dto) {
        String logBuilder = "";
        try {

            // Validation: Check if the GL Maintenance ID actually exists
            var moduleType = moduleConfigService.findModuleTypeById(dto.getModuleTypeId());
            var glIds = moduleType.getGlMaintenances().stream().map(GlMaintenance::getId).toList();

            var rmgtLastSuccessful = reconMgtService.fetchLatestSuccessRmgtByModule(moduleType.getId());
            Date requestDate = java.sql.Date.valueOf(dto.getReconDate());
            if(dto.getSessionId()!=null){
              var rmgt=  reconMgtService.findReconMgtByDateAndModuleTypeAndSessionId(requestDate,moduleType,dto.getSessionId());

            }else {
                reconMgtService.findReconMgtByDateAndModuleType(requestDate,moduleType,ReconMgtStatus.COMPLETED);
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
            log.warn("last roll back date {}  ::::api reconDate {}  ", moduleType.getLastRollBackDate(), dto.getReconDate());

            log.warn("recon date {} ::: rmgt Last succesful Date {}", requestDate, rmgtLastSuccessful.getReconDate());


            // store last session Id to be able to check
//           if (dto.getSessionId()!=null){
//
//           }


           if (moduleType.getLastRollBackDate() != null && dto.getReconDate().isBefore(moduleType.getLastRollBackDate().minusDays(1))) {
                throw new IllegalArgumentException("Roll back not allowed for date earlier than " + moduleType.getLastRollBackDate().minusDays(1));
            } else {

                if (requestDate
                        .compareTo(rmgtLastSuccessful.getReconDate()) > 0) {

                    logBuilder = "Roll back not allowed for date later than " + rmgtLastSuccessful.getReconDate();
                    throw new IllegalArgumentException(logBuilder);
                } else if (requestDate.compareTo(rmgtLastSuccessful.getReconDate()) < 0) {
                    logBuilder = "Roll back not allowed for date earlier than " + rmgtLastSuccessful.getReconDate();
                    throw new IllegalArgumentException(logBuilder);

                }
            }
            log.warn("starting roll back ");

            GlobalRollbackRequest request = new GlobalRollbackRequest();
//        request.setGlMaintenanceId(dto.getGlMaintenanceId());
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

        try {

            for (Long glMaintenanceId : request.getModuleType().getGlMaintenances().stream().map(GlMaintenance::getId).toList()) {
                GlMaintenance glInfo = glMaintenanceRepository.findById(glMaintenanceId).orElseThrow(() -> new ResourceNotFoundException("GlMaintenance Record not found."));

                Date targetDate = Date.from(request.getReconDate().atStartOfDay(ZoneId.systemDefault()).toInstant());

                // --- Start Processing ---
                request.setProcessingStatus(ProcessingStatus.IN_PROGRESS);
                request.setProcessedAt(LocalDateTime.now());
                globalRollbackRequestRepository.save(request);
                log.info("Rollback request {} is now IN_PROGRESS.", request.getId());
                if (request.getSessionId() != null) {
                    performTransactionDeletionBySession(glInfo, targetDate, request.getSessionId(), logBuilder);
                    performReconMgtDeletion(glInfo.getModuleType(), targetDate, request.getSessionId(), logBuilder);
                    performGlBalanceDeletion(glInfo.getId(), targetDate, request.getSessionId(), logBuilder);
//                    performVarianceCalcutionDeletion(glInfo,request.getReconDate(),request.getSessionId());

                } else {
                    performTransactionDeletion(glInfo, targetDate, logBuilder);
                    performReconMgtDeletion(glInfo.getModuleType(), targetDate, logBuilder);
                    performGlBalanceDeletion(glInfo.getId(), targetDate, logBuilder);
                    performVarianceCalcutionDeletion(glInfo, request.getReconDate());
                }

                if (glInfo.getModuleType().getReconType() == ReconType.FLOAT) {
                    performFloatTpDeletion(glInfo.getModuleType().getId(), targetDate, logBuilder);
                    performFloatCoreDeletion(glInfo.getModuleType().getId(), targetDate, logBuilder);
                }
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
            auditTrailProvider.log(SYSTEM_MODULES.ROLLBACK, AuditEventType.CREATE, AuditEventStatus.FAILED, Map.of("module id", request.getModuleType().getId()==null?"null":request.getModuleType().getId(), "module name", request.getModuleType().getModuleName()==null?"null":request.getModuleType().getModuleName(), "message", e.getMessage()), "RECONCILIATION");
            request.setProcessingLog(logBuilder.toString());
            throw e;
        }


        return globalRollbackRequestRepository.save(request);
    }

    private void performVarianceCalcutionDeletion(GlMaintenance glInfo, LocalDate targetDate) {
        varianceCalculationService.performVarianceCalculationDeletion(glInfo, targetDate);

    }

    // 6. Update a pending request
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
       return globalRollbackRequestRepository.findByModuleTypeAndProcessingStatus(moduleType,processingStatus);
}
    private void performTransactionDeletion(GlMaintenance glMaintance, Date targetDate, StringBuilder logBuilder) {
        var zoneId = ZoneId.systemDefault();
        Date startOfDay = Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atStartOfDay(zoneId).toInstant());
        Date endOfDay = Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atTime(23, 59, 59).atZone(zoneId).toInstant());

        int batchSize = 100_000;
        int deletedCount;
        do {
            deletedCount = transactionsRepository.deleteBatchByGlMaintenanceIdAndReconDateInBatch(
                    glMaintance.getId(), startOfDay, endOfDay, batchSize);
            log.info("Deleted batch of {} records for GL Number: {}", deletedCount, glMaintance.getGlNumber());
        } while (deletedCount == batchSize);

        Calendar cal = Calendar.getInstance();
        cal.setTime(targetDate);
        cal.add(Calendar.DAY_OF_MONTH, -1);
        Date previousDate = cal.getTime();

        int pageNumber = 0;
        Page<Transactions> page;
        do {
            Pageable pageable = PageRequest.of(pageNumber, batchSize);
//        page = transactionsRepository.findByGlMaintenance(glMaintance, pageable);
            page = transactionsRepository.findByGlMaintenanceAndLastCheckedDate(glMaintance, targetDate, pageable);


            List<Transactions> batch = page.getContent();
            updateTransactionStatuses(batch, previousDate, targetDate,null);

            transactionsRepository.saveAll(batch);
            log.info("Updated batch {} of {} transactions for GL Number: {}",
                    pageNumber + 1, page.getTotalPages(), glMaintance.getGlNumber());

            pageNumber++;
        } while (page.hasNext());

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
                        } catch (Exception e) {
                            log.error("Error deleting onboarded exception", e);
                        }
                        log.warn("Finished deleting onboarded exception");
                    });
                }
            });
        }

    }


    private void performTransactionDeletionBySession(GlMaintenance glMaintance, Date targetDate, Long sessionId, StringBuilder logBuilder) {
        log.warn("sessionId {}    reconDate {}", sessionId, targetDate);
        var zoneId = ZoneId.systemDefault();
        Date startOfDay = Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atStartOfDay(zoneId).toInstant());
        Date endOfDay = Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atTime(23, 59, 59).atZone(zoneId).toInstant());

        int batchSize = 100_000;
        int deletedCount;
        do {
            deletedCount = transactionsRepository.deleteBatchByGlMaintenanceIdAndReconDateAndSessionId(
                    glMaintance.getId(), startOfDay, endOfDay, sessionId, batchSize);
            log.info("Deleted batch of {} records for GL Number: {} and Session: {}", deletedCount, glMaintance.getGlNumber(), sessionId);
        } while (deletedCount == batchSize);

        Calendar cal = Calendar.getInstance();
        cal.setTime(targetDate);
        cal.add(Calendar.DAY_OF_MONTH, -1);
        Date previousDate = cal.getTime();

        int pageNumber = 0;
        Page<Transactions> page;
        do {
            Pageable pageable = PageRequest.of(pageNumber, batchSize);
//            page = transactionsRepository.findByGlMaintenanceAndSessionId(glMaintance, sessionId, pageable);
            page =
//                    transactionsRepository.findByGlMaintenanceAndSessionIdAndLastCheckedDate(glMaintance, sessionId, targetDate, pageable);
//transactionsRepository.findByGlMaintenanceAndLastCheckedDate(glMaintance, targetDate, pageable);
            transactionsRepository.findByGlMaintenanceAndLastCheckedDateAndLastCheckedSessionId(glMaintance, targetDate,sessionId, pageable);

            List<Transactions> batch = page.getContent();
            log.warn("Updating transaction status");
            updateTransactionStatuses(batch, previousDate, targetDate,sessionId);

            transactionsRepository.saveAll(batch);
            log.info("Updated batch {} of {} transactions for GL Number: {} and Session: {}",
                    pageNumber + 1, page.getTotalPages(), glMaintance.getGlNumber(), sessionId);

            pageNumber++;
        } while (page.hasNext());

        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL Number: %s, Session: %s and Date: %s.%n",
                glMaintance.getGlNumber(), sessionId, targetDate);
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
                        } catch (Exception e) {
                            log.error("Error deleting onboarded exception", e);
                        }
                        log.warn("Finished deleting onboarded exception");
                    });
                }
            });
        }

    }


//    private void updateTransactionStatuses(List<Transactions> transactions, Date previousDate, Date targetDate) {
//
//        LocalDate previousLocalDate = previousDate.toInstant()
//                .atZone(ZoneId.systemDefault())
//                .toLocalDate();
//
//        LocalDate targetLocalDate = targetDate.toInstant()
//                .atZone(ZoneId.systemDefault())
//                .toLocalDate();
//
//        for (Transactions transaction : transactions) {
//            if (transaction.getStatus().equals("Match")) {
//                transaction.setMatchDate(null);
//            }
//            if (transaction.getOutstandingTracker() == null) continue;
//            if (transaction.getSession() != null) {
//                // --- Session-aware status restoration ---
//                int sessionOrder = transaction.getSession().getSessionOrder();
//
//                String previousStatus;
//
//                if (sessionOrder == 1) {
//                    // First session: go to previousDate and find the LAST session used on that date
//                    // We don't know the last session ID upfront, so we scan all tracker entries
//                    // for previousDate and pick the one with the highest sessionId
//
//                    previousStatus = transaction.getOutstandingTracker().stream()
//                            .filter(ot -> {
//                                LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
//
////                                LocalDate reconLocal = ot.reconDate().toInstant()
////                                        .atZone(ZoneId.systemDefault())
////                                        .toLocalDate();
//                                return previousLocalDate.equals(reconLocal);
//                            })
//                            .max(Comparator.comparingLong(OutstandingTracker::sessionId))
//                            .map(OutstandingTracker::status)
//                            .orElse(null);
//                    log.warn("Outstanding tracker current status {} outstanding tracker previous status {}  transaction Id {}", transaction.getOutstandingTracker().toString(), previousStatus, transaction.getId());
//
//                } else {
//                    // Not the first session: go to same date, previous session (sessionOrder - 1)
//                    // Find the tracker entry matching previousDate's sessionId by order proximity
//                    Long currentSessionId = transaction.getSession().getId();
//
//                    previousStatus = transaction.getOutstandingTracker().stream()
//                            .filter(ot -> {
//                                LocalDate reconLocal = ot.reconDate().toInstant()
//                                        .atZone(ZoneId.systemDefault())
//                                        .toLocalDate();
//                                // Same date (targetLocalDate), session just before current
//                                return targetLocalDate.equals(reconLocal)
//                                        && ot.sessionId().equals(currentSessionId - 1);
//                            })
//                            .findFirst()
//                            .map(OutstandingTracker::status)
//                            .orElse(null);
//                }
//                log.warn("Outstanding tracker current status {} outstanding tracker previous status {}  transaction Id {}", transaction.getOutstandingTracker().toString(), previousStatus, transaction.getId());
//
//                if (previousStatus != null) {
//                    transaction.setStatus(previousStatus);
//                }
//
//            } else {
////
////                  No session:
//                var prevOutstandingTracker = transaction.getOutstandingTracker().stream()
//                        .filter(ot -> {
//                            LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
////                            LocalDate reconLocal = ot.reconDate().toInstant()
////                                    .atZone(ZoneId.systemDefault())
////                                    .toLocalDate();
//                            return previousLocalDate.equals(reconLocal);
//                        })
//                        .findFirst();
////                        .map(OutstandingTracker::status);
//
//                transaction.getOutstandingTracker().stream()
//                        .filter(ot -> {
//                            LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
////                            LocalDate reconLocal = ot.reconDate().toInstant()
////                                    .atZone(ZoneId.systemDefault())
////                                    .toLocalDate();
//                            return previousLocalDate.equals(reconLocal);
//                        })
//                        .findFirst()
//                        .map(OutstandingTracker::status)
//                        .ifPresent(transaction::setStatus);
//                log.warn("Outstanding tracker current status {} outstanding tracker previous status {}  transaction Id {}", transaction.getOutstandingTracker().toString(), prevOutstandingTracker.toString(), transaction.getId());
//
//                // Always remove the target date's tracker entry (regardless of session)
//
//                transaction.getOutstandingTracker().removeIf(ot -> {
//                    LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
//
////                LocalDate reconLocal = ot.reconDate().toInstant()
////                        .atZone(ZoneId.systemDefault())
////                        .toLocalDate();
//                    return reconLocal.equals(targetLocalDate);
//                });
//            }
//
//        }
////    }
//private void updateTransactionStatuses(List<Transactions> transactions, Date previousDate, Date targetDate) {
//
//    LocalDate previousLocalDate = previousDate.toInstant()
//            .atZone(ZoneId.systemDefault())
//            .toLocalDate();
//
//    LocalDate targetLocalDate = targetDate.toInstant()
//            .atZone(ZoneId.systemDefault())
//            .toLocalDate();
//
//    for (Transactions transaction : transactions) {
//        if (transaction.getStatus().equals("Match")) {
//            transaction.setMatchDate(null);
//        }
//        if (transaction.getOutstandingTracker() == null) continue;
//
//        if (transaction.getSession() != null) {
//            int sessionOrder = transaction.getSession().getSessionOrder();
//            Long currentSessionId = transaction.getSession().getId();
//            String previousStatus;
//
//            if (sessionOrder == 1) {
//                previousStatus = transaction.getOutstandingTracker().stream()
//                        .filter(ot -> {
//                            LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
//                            return previousLocalDate.equals(reconLocal);
//                        })
//                        .max(Comparator.comparingLong(OutstandingTracker::sessionId))
//                        .map(OutstandingTracker::status)
//                        .orElse(null);
//            } else {
//                previousStatus = transaction.getOutstandingTracker().stream()
//                        .filter(ot -> {
//                            LocalDate reconLocal = ot.reconDate().toInstant()
//                                    .atZone(ZoneId.systemDefault())
//                                    .toLocalDate();
//                            return targetLocalDate.equals(reconLocal)
//                                    && ot.sessionId().equals(currentSessionId - 1);
//                        })
//                        .findFirst()
//                        .map(OutstandingTracker::status)
//                        .orElse(null);
//            }
//
//            log.warn("Outstanding tracker current status {} outstanding tracker previous status {} transaction Id {}",
//                    transaction.getOutstandingTracker().toString(), previousStatus, transaction.getId());
//
//            if (previousStatus != null) {
//                transaction.setStatus(previousStatus);
//            }
//
//            // Remove tracker entry for targetDate + currentSessionId only
//            transaction.getOutstandingTracker().removeIf(ot -> {
//                LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
//                return reconLocal.equals(targetLocalDate)
//                        && ot.sessionId().equals(currentSessionId);
//            });
//
//        } else {
//            var prevOutstandingTracker = transaction.getOutstandingTracker().stream()
//                    .filter(ot -> {
//                        LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
//                        return previousLocalDate.equals(reconLocal);
//                    })
//                    .findFirst();
//
//            prevOutstandingTracker
//                    .map(OutstandingTracker::status)
//                    .ifPresent(transaction::setStatus);
//
//            log.warn("Outstanding tracker current status {} outstanding tracker previous status {} transaction Id {}",
//                    transaction.getOutstandingTracker().toString(), prevOutstandingTracker.toString(), transaction.getId());
//
//            // Remove tracker entry for targetDate (no session)
//            transaction.getOutstandingTracker().removeIf(ot -> {
//                LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
//                return reconLocal.equals(targetLocalDate);
//            });
//        }
//    }
//}

private void updateTransactionStatuses(List<Transactions> transactions, Date previousDate, Date targetDate,Long currentSessionId) {
    LocalDate previousLocalDate = toLocalDate(previousDate);
    LocalDate targetLocalDate = toLocalDate(targetDate);

    for (Transactions transaction : transactions) {
        resetMatchDateIfMatched(transaction);
        transaction.setLastCheckedDate(previousDate);
        if (transaction.getOutstandingTracker() == null) continue;

        if (transaction.getSession() != null) {
            if(transaction.getStatus().equals("Match")){
                transaction.setMatchedOnSessionId(null);
            }
            handleSessionAwareTransaction(transaction, previousLocalDate, targetLocalDate,currentSessionId);
        } else {
            handleNoSessionTransaction(transaction, previousLocalDate, targetLocalDate);
        }
    }
}

// ─── Helpers ─────────────────────────────────────────────────────────────────

    private LocalDate toLocalDate(Date date) {
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private LocalDate trackerLocalDate(OutstandingTracker ot) {
        return ((java.sql.Date) ot.reconDate()).toLocalDate();
    }

    private void resetMatchDateIfMatched(Transactions transaction) {
        if ("Match".equals(transaction.getStatus())) {
            transaction.setMatchDate(null);
        }
    }

// ─── Session-aware ────────────────────────────────────────────────────────────

    private void handleSessionAwareTransaction(Transactions transaction, LocalDate previousLocalDate, LocalDate targetLocalDate, Long currentSessionId) {
        int sessionOrder = moduleSessionRepository.findById(currentSessionId).orElse(null).getSessionOrder();
log.warn("Current session order :: {} ",sessionOrder);
        String previousStatus = sessionOrder == 1
                ? resolveStatusFromPreviousDate(transaction, previousLocalDate)
                : resolveStatusFromPreviousSession(transaction, targetLocalDate, currentSessionId);
        log.warn("Session-aware | txnId={} | currentTrackers={} | resolvedPreviousStatus={}",
                transaction.getId(), transaction.getOutstandingTracker(), previousStatus);

        if (previousStatus != null) {
            transaction.setStatus(previousStatus);
        }

        removeTrackerEntry(transaction, targetLocalDate, currentSessionId);
    }

    private String resolveStatusFromPreviousDate(Transactions transaction, LocalDate previousLocalDate) {
        // First session: look at previous date, pick tracker with highest sessionId
        log.warn("transaction {} previouse local date {}",transaction.getId(), previousLocalDate);
      var prevOutstandingTracker=  transaction.getOutstandingTracker().stream()
                .filter(ot -> previousLocalDate.equals(trackerLocalDate(ot)))
                .max(Comparator.comparingLong(OutstandingTracker::sessionId));
log.warn("previouse outstaanding tracker:: {}",prevOutstandingTracker.toString());
        prevOutstandingTracker.ifPresent(outstandingTracker -> transaction.setLastCheckedSessionId(outstandingTracker.sessionId()));
        return prevOutstandingTracker
                .map(OutstandingTracker::status)
                .orElse(null);
    }

    private String resolveStatusFromPreviousSession(Transactions transaction, LocalDate targetLocalDate, Long currentSessionId) {
        // Not first session: same date, session just before current (sessionId - 1)
       var previousOuTracker= transaction.getOutstandingTracker().stream()
                .filter(ot -> targetLocalDate.equals(trackerLocalDate(ot))
                        && ot.sessionId().equals(currentSessionId - 1))
                .findFirst();
        log.warn("previouse outstaanding tracker:: {}",previousOuTracker.toString());

        previousOuTracker.ifPresent(t->transaction.setLastCheckedSessionId(previousOuTracker.get().sessionId()));
        return previousOuTracker
                .map(OutstandingTracker::status)
                .orElse(null);
    }

//    private void removeTrackerEntry(Transactions transaction, LocalDate targetLocalDate, Long sessionId) {
//        boolean removed = transaction.getOutstandingTracker().removeIf(ot ->
//                trackerLocalDate(ot).equals(targetLocalDate)
//                        && ot.sessionId().equals(sessionId));
//
//        log.warn("removeTrackerEntry | txnId={} | targetDate={} | sessionId={} | removed={}",
//                transaction.getId(), targetLocalDate, sessionId, removed);
//    }

// ─── No session ───────────────────────────────────────────────────────────────

    private void handleNoSessionTransaction(Transactions transaction, LocalDate previousLocalDate, LocalDate targetLocalDate) {
        Optional<OutstandingTracker> previousTracker = findTrackerForDate(transaction, previousLocalDate);

        log.warn("No-session | txnId={} | currentTrackers={} | previousTracker={}",
                transaction.getId(), transaction.getOutstandingTracker(), previousTracker);

        previousTracker.map(OutstandingTracker::status).ifPresent(transaction::setStatus);

        removeTrackerEntry(transaction, targetLocalDate, null);
    }

    private Optional<OutstandingTracker> findTrackerForDate(Transactions transaction, LocalDate date) {
        return transaction.getOutstandingTracker().stream()
                .filter(ot -> date.equals(trackerLocalDate(ot)))
                .findFirst();
    }


    private void removeTrackerEntry(Transactions transaction, LocalDate targetLocalDate, Long sessionId) {
    log.warn("Entered here to remove records for the outstanding tracker with the diff recon_date in transactions and session Id is {}",sessionId);
        boolean removed = transaction.getOutstandingTracker().removeIf(ot -> {
            boolean dateMatches = trackerLocalDate(ot).equals(targetLocalDate);
            boolean sessionMatches = sessionId == null || ot.sessionId().equals(sessionId);
            return dateMatches && sessionMatches;
        });

        log.warn("removeTrackerEntry | txnId={} | targetDate={} | sessionId={} | removed={}",
                transaction.getId(), targetLocalDate, sessionId, removed);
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
        glBalanceRepository.deleteByGlMaintenance_IdAndReconDate(glId, targetDate);

        String logMsg = String.format("SUCCESS: Deleted from 'gl_balance' for GL_ACC: %s and Date: %s.%n",
                glId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performGlBalanceDeletion(Long glId, Date targetDate, Long sessionId, StringBuilder logBuilder) {
        glBalanceRepository.deleteByGlMaintenance_IdAndReconDateAndSession_Id(glId, targetDate, sessionId);

        String logMsg = String.format("SUCCESS: Deleted from 'gl_balance' for GL_ACC: %s and Date: %s.%n",
                glId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performFloatTpDeletion(Long moduleTypeId, Date targetDate, StringBuilder logBuilder) {
        floatTpRecordRepository.deleteByModuleType_IdAndReconDate(moduleTypeId, targetDate);
        String logMsg = String.format("SUCCESS: Deleted from 'float_tp_record' for module_type_id: %s and Date: %s.%n",
                moduleTypeId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performFloatCoreDeletion(Long moduleTypeId, Date targetDate, StringBuilder logBuilder) {
        floatCoreRecordRepository.deleteByModuleType_IdAndReconDate(moduleTypeId, targetDate);
        String logMsg = String.format("SUCCESS: Deleted from 'float_core_record' for module_type_id: %s and Date: %s.%n",
                moduleTypeId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private String joinRbDateModuleId(LocalDate rollbackRequestDate, String moduleId) {
        return String.join(",", rollbackRequestDate.toString(), moduleId);
    }

    private String[] splitRbDateModuleId(String value) {
        return value.split(",");
    }

}

