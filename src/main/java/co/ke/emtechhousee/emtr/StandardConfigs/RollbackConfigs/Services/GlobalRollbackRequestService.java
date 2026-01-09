package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Services;

import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services.GlMaintenanceService;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.UpdateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Repositories.GlobalRollbackRequestRepository;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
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
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@RequiredArgsConstructor
@Service
@Slf4j
public class GlobalRollbackRequestService {

    private final GlobalRollbackRequestRepository GlobalRollbackRequestRepository;
    private final TransactionsRepository transactionsRepository;
    private final ReconMgtRepo reconMgtRepo;

    private final GLBalanceRepository glBalanceRepository;

    private final GlMaintenanceRepository glMaintenanceRepository;

    private final GlMaintenanceService glMaintenanceService;

    // 1. Create a new request
    public void createRequest(CreateRollbackRequestDto dto) {
        List<GlobalRollbackRequest> requests=new ArrayList<>();

        // Validation: Check if the GL Maintenance ID actually exists
        for(Long glMaintanceId: dto.getGlMaintenanceId()) {
            boolean glExists = glMaintenanceRepository.existsById(glMaintanceId);

            if (!glExists) {
                throw new ResourceNotFoundException("Cannot create rollback request. GL Maintenance Record with ID " + dto.getGlMaintenanceId() + " does not exist.");
            }

            GlobalRollbackRequest request = new GlobalRollbackRequest();
            request.setGlMaintenanceId(glMaintanceId);
            request.setReconDate(dto.getReconDate());
            request.setReason(dto.getReason());

            // Initialize default status
            request.setRequestStatus(RequestStatus.PENDING_APPROVAL);
            request.setProcessingStatus(ProcessingStatus.PENDING);
            requests.add(request);
        }
         GlobalRollbackRequestRepository.saveAll(requests);
    }

    public Page<GlobalRollbackRequest> getAllRequests(Pageable pageable) {
        return GlobalRollbackRequestRepository.findAll(pageable);
    }

    public GlobalRollbackRequest getRequestById(Long id) {
        return GlobalRollbackRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Global Rollback Request with ID " + id + " not found."));
    }

    public GlobalRollbackRequest verifyRequest(Long id, VerifyRollbackRequestDto dto) {
        GlobalRollbackRequest request = getRequestById(id);

        if (request.getRequestStatus() != RequestStatus.PENDING_APPROVAL) {
            throw new ResourceValidationException("Request can only be verified if it is in PENDING_APPROVAL status.");
        }

        if (dto.getAction() == VerificationAction.APPROVE) {
            request.setRequestStatus(RequestStatus.APPROVED);
        } else {
            request.setRequestStatus(RequestStatus.REJECTED);
        }
        request.setVerifierRemarks(dto.getRemarks());
        request.setVerifiedAt(LocalDateTime.now());
        processRequest(id);

        return GlobalRollbackRequestRepository.save(request);
    }

    @Transactional
    public GlobalRollbackRequest processRequest(Long id) {
        GlobalRollbackRequest request = getRequestById(id);

        // Validate state
//        if (request.getRequestStatus() != RequestStatus.APPROVED) {
//            throw new ResourceValidationException("Cannot process a request that is not APPROVED.");
//        }
        if (request.getProcessingStatus() != ProcessingStatus.PENDING) {
            throw new ResourceValidationException("Request has already been processed or is in progress.");
        }

        // We need the GL Number for ReconMgt and GLBalance tables
        GlMaintenance glInfo = glMaintenanceRepository.findById(request.getGlMaintenanceId())
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance ID " + request.getGlMaintenanceId() + " not found during processing."));

        Date targetDate = Date.from(request.getReconDate().atStartOfDay(ZoneId.systemDefault()).toInstant());

        // --- Start Processing ---
        request.setProcessingStatus(ProcessingStatus.IN_PROGRESS);
        request.setProcessedAt(LocalDateTime.now());
        GlobalRollbackRequestRepository.save(request);
        log.info("Rollback request {} is now IN_PROGRESS.", id);

        StringBuilder logBuilder = new StringBuilder();

        try {
            performTransactionDeletion(request, targetDate, logBuilder);
            performReconMgtDeletion(glInfo, targetDate, logBuilder);
            performGlBalanceDeletion(glInfo.getGlNumber(), targetDate, logBuilder);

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

        return GlobalRollbackRequestRepository.save(request);
    }

    // 6. Update a pending request
    public GlobalRollbackRequest updateRequest(Long id, UpdateRollbackRequestDto dto) {
        GlobalRollbackRequest request = getRequestById(id);

        if (request.getRequestStatus() != RequestStatus.PENDING_APPROVAL) {
            throw new ResourceValidationException("Request can only be updated if it is in PENDING_APPROVAL status.");
        }
        request.setReason(dto.getReason());
        return GlobalRollbackRequestRepository.save(request);
    }


    private void performTransactionDeletion(GlobalRollbackRequest request, Date targetDate, StringBuilder logBuilder) {
        transactionsRepository.deleteByGlMaintenanceIdAndReconDate(request.getGlMaintenanceId(), targetDate);

        String logMsg = String.format("SUCCESS: Deleted from 'transactions' for GL_ID: %d and Date: %s.%n",
                request.getGlMaintenanceId(), targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performReconMgtDeletion(GlMaintenance glMaintenance, Date targetDate, StringBuilder logBuilder) {
        glMaintenanceService.deleteGlMaintenance(glMaintenance.getId());


        String logMsg = String.format("SUCCESS: Deleted from 'recon_mgt' for GL_NUM: %s and Date: %s.%n",
                glMaintenance.getGlNumber(), targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void performGlBalanceDeletion(String glAccount, Date targetDate, StringBuilder logBuilder) {
        glBalanceRepository.deleteByGlAccountAndReconDate(glAccount, targetDate);

        String logMsg = String.format("SUCCESS: Deleted from 'gl_balance' for GL_ACC: %s and Date: %s.%n",
                glAccount, targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }
}