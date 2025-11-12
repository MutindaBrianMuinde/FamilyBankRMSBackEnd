package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Services;

import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.UpdateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Repositories.GlobalRollbackRequestRepository;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@Slf4j
public class GlobalRollbackRequestService {

    @Autowired
    private GlobalRollbackRequestRepository repository;

    // 1. Create a new request
    public GlobalRollbackRequest createRequest(CreateRollbackRequestDto dto) {
        GlobalRollbackRequest request = new GlobalRollbackRequest();
        request.setGlMaintenanceId(dto.getGlMaintenanceId());
        request.setReconDate(dto.getReconDate());
        request.setReason(dto.getReason());
        // Identity fields are intentionally left null/empty as per requirement
        return repository.save(request);
    }

    // 2. Fetch all requests with filters
    public Page<GlobalRollbackRequest> getAllRequests(Pageable pageable) {
        return repository.findAll(pageable);
    }


    // 3. Get a single request by ID
    public GlobalRollbackRequest getRequestById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Global Rollback Request with ID " + id + " not found."));
    }

    // 4. Verify a request (Approve/Reject)
    public GlobalRollbackRequest verifyRequest(Long id, VerifyRollbackRequestDto dto) {
        GlobalRollbackRequest request = getRequestById(id);

        if (request.getRequestStatus() != RequestStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Request can only be verified if it is in PENDING_APPROVAL status.");
        }

        if (dto.getAction() == VerificationAction.APPROVE) {
            request.setRequestStatus(RequestStatus.APPROVED);
        } else {
            request.setRequestStatus(RequestStatus.REJECTED);
        }
        request.setVerifierRemarks(dto.getRemarks());
        request.setVerifiedAt(LocalDateTime.now());

        return repository.save(request);
    }

    // 5. Process an approved request (PLACEHOLDER ACTIONS)
    public GlobalRollbackRequest processRequest(Long id) {
        GlobalRollbackRequest request = getRequestById(id);

        // Validate state
        if (request.getRequestStatus() != RequestStatus.APPROVED) {
            throw new IllegalStateException("Cannot process a request that is not APPROVED.");
        }
        if (request.getProcessingStatus() != ProcessingStatus.PENDING) {
            throw new IllegalStateException("Request has already been processed or is in progress.");
        }

        // --- Start Processing ---
        request.setProcessingStatus(ProcessingStatus.IN_PROGRESS);
        request.setProcessedAt(LocalDateTime.now());
        repository.save(request);
        log.info("Rollback request {} is now IN_PROGRESS.", id);

        StringBuilder logBuilder = new StringBuilder();

        try {
            // --- Placeholder Actions ---
            simulateTransactionDeletion(request, logBuilder);
            simulateReconMgtDeletion(request, logBuilder);
            simulateGlBalanceDeletion(request, logBuilder);

            // --- Finalize ---
            request.setProcessingStatus(ProcessingStatus.COMPLETED);
            request.setProcessingLog(logBuilder.toString());
            log.info("Rollback request {} completed successfully.", id);

        } catch (Exception e) {
            log.error("Error processing rollback request {}: {}", id, e.getMessage());
            request.setProcessingStatus(ProcessingStatus.FAILED);
            logBuilder.append("ERROR: ").append(e.getMessage());
            request.setProcessingLog(logBuilder.toString());
        }

        return repository.save(request);
    }

    // 6. Update a pending request
    public GlobalRollbackRequest updateRequest(Long id, UpdateRollbackRequestDto dto) {
        GlobalRollbackRequest request = getRequestById(id);

        if (request.getRequestStatus() != RequestStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Request can only be updated if it is in PENDING_APPROVAL status.");
        }
        request.setReason(dto.getReason());
        return repository.save(request);
    }

    // --- Private Placeholder Methods ---
    private void simulateTransactionDeletion(GlobalRollbackRequest request, StringBuilder logBuilder) {
        String logMsg = String.format("SUCCESS: Would delete from 'transactions' where gl_maintenance_id = %d and recon_date = %s.%n",
                request.getGlMaintenanceId(), request.getReconDate());
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void simulateReconMgtDeletion(GlobalRollbackRequest request, StringBuilder logBuilder) {
        String logMsg = String.format("SUCCESS: Would delete from 'recon_mgt' where gl_maintenance_id = %d and recon_date = %s.%n",
                request.getGlMaintenanceId(), request.getReconDate());
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    private void simulateGlBalanceDeletion(GlobalRollbackRequest request, StringBuilder logBuilder) {
        String logMsg = String.format("SUCCESS: Would delete from 'gl_balance' where gl_maintenance_id = %d and recon_date = %s.%n",
                request.getGlMaintenanceId(), request.getReconDate());
        log.info(logMsg);
        logBuilder.append(logMsg);
    }
}