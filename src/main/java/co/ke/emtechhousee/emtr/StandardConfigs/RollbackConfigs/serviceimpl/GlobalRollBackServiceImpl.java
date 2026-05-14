package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.serviceimpl;

import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatCoreRecordRepository;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatTpRecordRepository;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.OutstandingTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services.ModuleConfigService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.GlobalRollbackResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.UpdateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.ProcessingStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.RequestStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.VerificationAction;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Repositories.GlobalRollbackRequestRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Repositories.GlobalRollbackRequestSpecification;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Services.GlobalRollbackRequestService;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.enums.RollBackType;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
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
    private final ModuleSessionRepository moduleSessionRepository;
    private final VarianceCalculationService varianceCalculationService;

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
        if (verifyRollbackRequestDto.getAction() == VerificationAction.APPROVE) {
            if (requestRollBack.getSessionId() != null) {
                settlementRepository.deleteByModuleTypeAndSettlementDateAndSession_Id(requestRollBack.getModuleType(), date, requestRollBack.getSessionId());
            } else {
                settlementRepository.deleteByModuleTypeAndSettlementDate(requestRollBack.getModuleType(), date);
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


        // Validation: Check if the GL Maintenance ID actually exists
        var moduleType = moduleConfigService.findModuleTypeById(dto.getModuleTypeId());
        var glIds = moduleType.getGlMaintenances().stream().map(GlMaintenance::getId).toList();

//        var gl = glMaintenanceRepository.findById(dto.getGlMaintenanceId().getFirst()).orElseThrow(() -> new ResourceNotFoundException("GlMaintenance id not found"));
//        var moduleType = gl.getModuleType();
//        log.warn("module type id{}", moduleType.getId());
//        var reconDateAsDate = Date.from(dto.getReconDate().atStartOfDay(ZoneOffset.UTC).toInstant());

//        var rmgt = reconMgtService.findReconMgtByDateAndModuleType(reconDateAsDate, moduleType, ReconMgtStatus.COMPLETED);

//        if (moduleType.getLastRollBackDate() == null) {
//            var rgmt = reconMgtService.fetchLatestSuccessRmgtByModule(moduleType.getId());
//            if (rgmt.getReconDate().compareTo(dto.getReconDate()) != 0) {
//                log.warn("rmgt Date {}  api date {}",rmgt.getReconDate(),reconDateAsDate);
//                throw new ResourceValidationException("Roll back not allowed for date later than " + rmgt.getReconDate().toString());
//            }
//        }
//        if (moduleType.getLastRollBackDate() != null && !dto.getReconDate().minusDays(1).isEqual(moduleType.getLastRollBackDate())) {
//            log.warn("recon last rollback date is   {}", moduleType.getLastRollBackDate());
//
//            throw new IllegalArgumentException("Roll back not allowed for date later than " + moduleType.getLastRollBackDate().minusDays(1));
//        } else {
//            var rgmt = reconMgtService.fetchLatestSuccessRmgtByModule(moduleType.getId());
//            log.warn("recon mgt {}", rgmt.toString());
//            if (rgmt.getReconDate().compareTo(reconDateAsDate) == 0) {
//                throw new ResourceValidationException("Roll back not allowed for date later than " + rmgt.getReconDate().toString());
//            }
//        }
        var rmgtLastSuccessful = reconMgtService.fetchLatestSuccessRmgtByModule(moduleType.getId());
        Date requestDate = java.sql.Date.valueOf(dto.getReconDate());

        log.warn("last roll back date {}  ::::api reconDate {}  ", moduleType.getLastRollBackDate(), dto.getReconDate());
        log.warn("recon date {} ::: rmgt Date {}", requestDate, rmgtLastSuccessful.getReconDate());

        if (moduleType.getLastRollBackDate() != null && dto.getReconDate().isBefore(moduleType.getLastRollBackDate().minusDays(1))) {
            throw new IllegalArgumentException("Roll back not allowed for date earliear than " + moduleType.getLastRollBackDate().minusDays(1));
        } else {

            if (requestDate
//                    Date.from(
//                    dto.getReconDate()
//                            .atStartOfDay(ZoneId.of("Africa/Nairobi"))
//                            .toInstant())

                    .compareTo(rmgtLastSuccessful.getReconDate()) > 0) {
log.warn("Rolling back for date that is greater than initial last roll back Date");
//
                throw new IllegalArgumentException("Roll back not allowed for date later than " + rmgtLastSuccessful.getReconDate());
            } else if (requestDate.compareTo(rmgtLastSuccessful.getReconDate()) < 0) {

                throw new IllegalArgumentException("Roll back not allowed for date earlier than " + rmgtLastSuccessful.getReconDate());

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
                throw new ResourceNotFoundException("Cannot create rollback request. GL Maintenance Record with ID " + glIds + " does not exist.");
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


        return GlobalRollbackResponseDTO.fromGlobalRollbackRequest(gr, null);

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
            request.setProcessingLog(logBuilder.toString());
            log.info("Rollback request {} completed successfully.", request.getId());
            request.setLastRollBackDate(lastRollBackDate);

        } catch (Exception e) {
            log.error("Error processing rollback request {}: {}", request.getId(), e.getMessage());
            request.setProcessingStatus(ProcessingStatus.FAILED);
            logBuilder.append("ERROR: ").append(e.getMessage());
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

//
//    private void performTransactionDeletion(GlMaintenance glMaintance, Date targetDate, StringBuilder logBuilder) {
//        var zoneId = ZoneId.systemDefault();
//        transactionsRepository.deleteByGlMaintenanceIdAndReconDate(glMaintance.getId(), Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atStartOfDay(zoneId).toInstant()),
//                Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atTime(23, 59, 59).atZone(zoneId).toInstant()));
//        List<Transactions> transactions = transactionsRepository.findByGlMaintenance(glMaintance);
//
//        Calendar cal = Calendar.getInstance();
//        cal.setTime(targetDate);
//        cal.add(Calendar.DAY_OF_MONTH, -1);
//        Date previousDate = cal.getTime();
//
//        for (Transactions transaction : transactions) {
//
//            if (transaction.getOutstandingTracker() == null) {
//                continue;
//            }
//
//            transaction.getOutstandingTracker().stream()
//                    .filter(ot -> previousDate.equals(ot.reconDate()))
//                    .findFirst()
//                    .map(OutstandingTracker::status)
//                    .ifPresent(transaction::setStatus);
//        }
//        transactionsRepository.saveAll(transactions);
//
//
//        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL Number: %s and Date: %s.%n",
//                glMaintance.getGlNumber(), targetDate);
//        log.info(logMsg);
//        logBuilder.append(logMsg);
//    }

    //    private void performTransactionDeletion(GlMaintenance glMaintance, Date targetDate, StringBuilder logBuilder) {
//        var zoneId = ZoneId.systemDefault();
//        Date startOfDay = Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atStartOfDay(zoneId).toInstant());
//        Date endOfDay = Date.from(targetDate.toInstant().atZone(zoneId).toLocalDate().atTime(23, 59, 59).atZone(zoneId).toInstant());
//
//        // Batch delete in chunks of 100k
//        int batchSize = 100_000;
//        int deletedCount;
//        do {
//            deletedCount = transactionsRepository.deleteBatchByGlMaintenanceIdAndReconDateInBatch(
//                    glMaintance.getId(), startOfDay, endOfDay, batchSize);
//            log.info("Deleted batch of {} records for GL Number: {}", deletedCount, glMaintance.getGlNumber());
//        } while (deletedCount == batchSize);
//
//        // Compute previous date once
//        Calendar cal = Calendar.getInstance();
//        cal.setTime(targetDate);
//        cal.add(Calendar.DAY_OF_MONTH, -1);
//        Date previousDate = cal.getTime();
//
//        // Fetch and update in batches
//        int pageNumber = 0;
//        Page<Transactions> page;
//        do {
//            Pageable pageable = PageRequest.of(pageNumber, batchSize);
//            page = transactionsRepository.findByGlMaintenance(glMaintance, pageable);
//
//            List<Transactions> batch = page.getContent();
//
//            for (Transactions transaction : batch) {
//                if (transaction.getOutstandingTracker() == null) {
//                    continue;
//                }
//
//                transaction.getOutstandingTracker().stream()
//                        .filter(ot -> previousDate.equals(ot.reconDate()))
//                        .findFirst()
//                        .map(OutstandingTracker::status)
//                        .ifPresent(transaction::setStatus);
//            }
//
//            transactionsRepository.saveAll(batch);
//            log.info("Updated batch {} of {} transactions for GL Number: {}",
//                    pageNumber + 1, page.getTotalPages(), glMaintance.getGlNumber());
//
//            pageNumber++;
//        } while (page.hasNext());
//
//        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL Number: %s and Date: %s.%n",
//                glMaintance.getGlNumber(), targetDate);
//        log.info(logMsg);
//        logBuilder.append(logMsg);
//    }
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
            updateTransactionStatuses(batch, previousDate, targetDate);

            transactionsRepository.saveAll(batch);
            log.info("Updated batch {} of {} transactions for GL Number: {}",
                    pageNumber + 1, page.getTotalPages(), glMaintance.getGlNumber());

            pageNumber++;
        } while (page.hasNext());

        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL Number: %s and Date: %s.%n",
                glMaintance.getGlNumber(), targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
        var rmgtEarliestSucceful= reconMgtService.fetcharliestSuccessRmgtByModule(glMaintance.getModuleType().getId());
        if (rmgtEarliestSucceful.getReconDate().equals(targetDate)) {
            CompletableFuture.runAsync(() ->{
                    log.warn("Started deleting onboarded exception");

            transactionsRepository.deleteAllByGlMaintenance_Id(glMaintance.getId());
                    log.warn("finished deleting onboarded exception");}
            );
        }

    }


    private void performTransactionDeletionBySession(GlMaintenance glMaintance, Date targetDate, Long sessionId, StringBuilder logBuilder) {
        log.warn("sessionId {}    reconDate {}",sessionId,targetDate);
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
            page = transactionsRepository.findByGlMaintenanceAndSessionIdAndLastCheckedDate(glMaintance, sessionId, targetDate, pageable);


            List<Transactions> batch = page.getContent();
            log.warn("Updating transaction status");
            updateTransactionStatuses(batch, previousDate, targetDate);

            transactionsRepository.saveAll(batch);
            log.info("Updated batch {} of {} transactions for GL Number: {} and Session: {}",
                    pageNumber + 1, page.getTotalPages(), glMaintance.getGlNumber(), sessionId);

            pageNumber++;
        } while (page.hasNext());

        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL Number: %s, Session: %s and Date: %s.%n",
                glMaintance.getGlNumber(), sessionId, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
        var rmgtEarliestSucceful= reconMgtService.fetcharliestSuccessRmgtByModule(glMaintance.getModuleType().getId());
        if (rmgtEarliestSucceful.getReconDate().equals(targetDate)) {
            CompletableFuture.runAsync(() ->{
                log.warn("Started deleting onboarded exception");

                transactionsRepository.deleteAllByGlMaintenance_Id(glMaintance.getId());
                log.warn("finished deleting onboarded exception");}
            );       }

    }


    private void updateTransactionStatuses(List<Transactions> transactions, Date previousDate, Date targetDate) {

        LocalDate previousLocalDate = previousDate.toInstant()
                .atZone(ZoneId.systemDefault())
                .toLocalDate();

        LocalDate targetLocalDate = targetDate.toInstant()
                .atZone(ZoneId.systemDefault())
                .toLocalDate();

        for (Transactions transaction : transactions) {
            if (transaction.getOutstandingTracker() == null) continue;

            if (transaction.getSession() != null) {
                // --- Session-aware status restoration ---
                int sessionOrder = transaction.getSession().getSessionOrder();
                String previousStatus;

                if (sessionOrder == 1) {
                    // First session: go to previousDate and find the LAST session used on that date
                    // We don't know the last session ID upfront, so we scan all tracker entries
                    // for previousDate and pick the one with the highest sessionId
                    previousStatus = transaction.getOutstandingTracker().stream()
                            .filter(ot -> {
                                LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();

//                                LocalDate reconLocal = ot.reconDate().toInstant()
//                                        .atZone(ZoneId.systemDefault())
//                                        .toLocalDate();
                                return previousLocalDate.equals(reconLocal);
                            })
                            .max(Comparator.comparingLong(OutstandingTracker::sessionId))
                            .map(OutstandingTracker::status)
                            .orElse(null);
                } else {
                    // Not the first session: go to same date, previous session (sessionOrder - 1)
                    // Find the tracker entry matching previousDate's sessionId by order proximity
                    Long currentSessionId = transaction.getSession().getId();

                    previousStatus = transaction.getOutstandingTracker().stream()
                            .filter(ot -> {
                                LocalDate reconLocal = ot.reconDate().toInstant()
                                        .atZone(ZoneId.systemDefault())
                                        .toLocalDate();
                                // Same date (targetLocalDate), session just before current
                                return targetLocalDate.equals(reconLocal)
                                        && ot.sessionId().equals(currentSessionId - 1);
                            })
                            .findFirst()
                            .map(OutstandingTracker::status)
                            .orElse(null);
                }

                if (previousStatus != null) {
                    transaction.setStatus(previousStatus);
                }

            } else {
                //  No session:
                transaction.getOutstandingTracker().stream()
                        .filter(ot -> {
                            LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();
//                            LocalDate reconLocal = ot.reconDate().toInstant()
//                                    .atZone(ZoneId.systemDefault())
//                                    .toLocalDate();
                            return previousLocalDate.equals(reconLocal);
                        })
                        .findFirst()
                        .map(OutstandingTracker::status)
                        .ifPresent(transaction::setStatus);
            }

            // Always remove the target date's tracker entry (regardless of session)
            transaction.getOutstandingTracker().removeIf(ot -> {
                LocalDate reconLocal = ((java.sql.Date) ot.reconDate()).toLocalDate();

//                LocalDate reconLocal = ot.reconDate().toInstant()
//                        .atZone(ZoneId.systemDefault())
//                        .toLocalDate();
                return reconLocal.equals(targetLocalDate);
            });
        }

    }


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

