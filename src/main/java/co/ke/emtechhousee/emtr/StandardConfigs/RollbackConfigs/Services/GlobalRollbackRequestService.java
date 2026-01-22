package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Services;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.GlobalRollbackResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.UpdateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Repositories.GlobalRollbackRequestRepository;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtService;
import co.ke.emtechhousee.emtr.baseclass.BaseConfig;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@RequiredArgsConstructor
@Service
@Slf4j
public class GlobalRollbackRequestService extends BaseConfig {

    private final GlobalRollbackRequestRepository globalRollbackRequestRepository;
    private final TransactionsRepository transactionsRepository;
    private final ReconMgtService reconMgtService;
    private final GLBalanceRepository glBalanceRepository;

    private final GlMaintenanceRepository glMaintenanceRepository;


    // 1. Create a new request
    @Transactional
    public GlobalRollbackRequest createRequest(CreateRollbackRequestDto dto) {
//        if (dto.getReconDate().isBefore(LocalDate.now().minusDays(1))) {
//            throw new IllegalArgumentException("Roll back not allowed for date later than " + LocalDate.now().minusDays(1));
//        }
        // Validation: Check if the GL Maintenance ID actually exists
        GlobalRollbackRequest request = new GlobalRollbackRequest();
        request.setGlMaintenanceId(dto.getGlMaintenanceId());
        request.setRequestedBy(getCurrentEmail());
        for (Long glMaintanceId : dto.getGlMaintenanceId()) {
            boolean glExists = glMaintenanceRepository.existsById(glMaintanceId);

            if (!glExists) {
                throw new ResourceNotFoundException("Cannot create rollback request. GL Maintenance Record with ID " + dto.getGlMaintenanceId() + " does not exist.");
            }


        }
        request.setReconDate(dto.getReconDate());
        request.setReason(dto.getReason());

        // Initialize default status
        request.setRequestStatus(RequestStatus.PENDING_APPROVAL);
        request.setProcessingStatus(ProcessingStatus.PENDING);
        return globalRollbackRequestRepository.save(request);

    }

    public Page<GlobalRollbackResponseDTO> getAllRequests(Pageable pageable) {

        Page<GlobalRollbackRequest> page =
                globalRollbackRequestRepository.findAll(pageable);

        return page.map(gr -> {

            List<String> glNames = glMaintenanceRepository
                    .findAllById(gr.getGlMaintenanceId())
                    .stream()
                    .map(GlMaintenance::getGlName)
                    .toList();

            return GlobalRollbackResponseDTO
                    .fromGlobalRollbackRequest(gr, glNames);
        });
    }


    public GlobalRollbackRequest getRequestById(Long id) {
        return globalRollbackRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Global Rollback Request with ID " + id + " not found."));
    }

    @Transactional
    public GlobalRollbackRequest verifyRequest(VerifyRollbackRequestDto verifyRollbackRequestDto) {
        GlobalRollbackRequest request = getRequestById(verifyRollbackRequestDto.getEntityId());

        if (request.getRequestStatus() != RequestStatus.PENDING_APPROVAL) {
            throw new ResourceValidationException("Request can only be verified if it is in PENDING_APPROVAL status.");
        }

        if (verifyRollbackRequestDto.getAction() == VerificationAction.APPROVE) {
            request.setVerifiedAt(LocalDateTime.now());
            processRequest(verifyRollbackRequestDto.getEntityId());
            request.setRequestStatus(RequestStatus.APPROVED);
        } else {
            request.setRequestStatus(RequestStatus.REJECTED);
            request.setProcessingStatus(ProcessingStatus.COMPLETED);
        }
        request.setVerifierRemarks(verifyRollbackRequestDto.getRemarks());


        return globalRollbackRequestRepository.save(request);
    }

    @Transactional
    public GlobalRollbackRequest processRequest(Long id) {
        GlobalRollbackRequest request = getRequestById(id);


        if (request.getProcessingStatus() != ProcessingStatus.PENDING) {
            throw new ResourceValidationException("Request has already been processed or is in progress.");
        }

        StringBuilder logBuilder = new StringBuilder();

        try {

            for (Long glMaintenanceId : request.getGlMaintenanceId()) {
                GlMaintenance glInfo = glMaintenanceRepository.findById(glMaintenanceId).orElseThrow(() -> new ResourceNotFoundException("GlMaintenance Record not found."));

                Date targetDate = Date.from(request.getReconDate().atStartOfDay(ZoneId.systemDefault()).toInstant());

                // --- Start Processing ---
                request.setProcessingStatus(ProcessingStatus.IN_PROGRESS);
                request.setProcessedAt(LocalDateTime.now());
                globalRollbackRequestRepository.save(request);
                log.info("Rollback request {} is now IN_PROGRESS.", id);


                performTransactionDeletion(glInfo, targetDate, logBuilder);
//                performReconMgtDeletion(glInfo, targetDate, logBuilder);
                performGlBalanceDeletion(glInfo.getGlNumber(), targetDate, logBuilder);
            }
            // --- Finalize ---
            request.setProcessingStatus(ProcessingStatus.COMPLETED);
            request.setProcessingLog(logBuilder.toString());
            log.info("Rollback request {} completed successfully.", id);

        } catch (Exception e) {
            log.error("Error processing rollback request {}: {}", id, e.getMessage());
            request.setProcessingStatus(ProcessingStatus.FAILED);
            logBuilder.append("ERROR: ").append(e.getMessage());
            request.setProcessingLog(logBuilder.toString());
            throw e;
        }

        return globalRollbackRequestRepository.save(request);
    }

    // 6. Update a pending request
    public GlobalRollbackRequest updateRequest(Long glMaintanceId, UpdateRollbackRequestDto dto) {
        GlobalRollbackRequest request = getRequestById(glMaintanceId);

        if (request.getRequestStatus() != RequestStatus.PENDING_APPROVAL) {
            throw new ResourceValidationException("Request can only be updated if it is in PENDING_APPROVAL status.");
        }
        request.setReason(dto.getReason());
        return globalRollbackRequestRepository.save(request);
    }


    private void performTransactionDeletion(GlMaintenance glMaintance, Date targetDate, StringBuilder logBuilder) {
        transactionsRepository.deleteByGlMaintenanceIdAndReconDate(glMaintance.getId(), targetDate);
        List<Transactions> transactions = transactionsRepository.findByGlMaintenance(glMaintance);

        Calendar cal = Calendar.getInstance();
        cal.setTime(targetDate);
        cal.add(Calendar.DAY_OF_MONTH, -1);
        Date previousDate = cal.getTime();

        for (Transactions transaction : transactions) {
            String outstandingTrackerStatus;

            if (transaction.getOutstandingTracker() == null) {
                continue;
            }

            outstandingTrackerStatus =
                    transaction.getOutstandingTracker().stream()
                            .filter(ot -> previousDate.equals(ot.reconDate())).findFirst()
                            .orElse(null).status();
            if (outstandingTrackerStatus != null) {

                transaction.setStatus(outstandingTrackerStatus);
            }

        }
        transactionsRepository.saveAll(transactions);


        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL Number: %s and Date: %s.%n",
                glMaintance.getGlNumber(), targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

//    private void performReconMgtDeletion(GlMaintenance glMaintenance, Date targetDate, StringBuilder logBuilder) {
//
//
//        reconMgtService.deleteReconMgmtByGlMaintanceId(glMaintenance, targetDate);
//        String logMsg = String.format("SUCCESS: Deleted from 'recon_mgt' for GL_NUM: %s and Date: %s.%n",
//                glMaintenance.getGlNumber(), targetDate);
//        log.info(logMsg);
//        logBuilder.append(logMsg);
//    }

    private void performGlBalanceDeletion(String glAccount, Date targetDate, StringBuilder logBuilder) {
        glBalanceRepository.deleteByGlAccountAndReconDate(glAccount, targetDate);

        String logMsg = String.format("SUCCESS: Deleted from 'gl_balance' for GL_ACC: %s and Date: %s.%n",
                glAccount, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }
}