package co.ke.emtechhousee.emtr.ManualExecution.Services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ManualExecution.DTO.*;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchAction;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchReviewDTO;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchStatus;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.*;
import co.ke.emtechhousee.emtr.ReconEngine.models.ManualExecutionRequest;
import co.ke.emtechhousee.emtr.ReconEngine.models.ManualExecutionTransaction;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.models.VarianceTracker;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.ManualExecutionRequestRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.VarianceTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsService;
import co.ke.emtechhousee.emtr.Utils.Analytics.TransactionDTO;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static ch.qos.logback.core.joran.JoranConstants.NULL;

@Service
@RequiredArgsConstructor
@Slf4j
public class ManualExecutionService {

    private final GlMaintenanceRepository glMaintenanceRepository;
    private final TransactionsRepository transactionsRepository;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final AuditTrailProvider auditTrailProvider;
    private final VarianceTrackerRepository varianceTrackerRepository;
    private final ManualExecutionRequestRepository manualMatchRequestRepository;
    private final DynamicAnalyticsService dynamicAnalyticsService;
    private final DynamicAnalyticsRepository analyticsRepository;
    private final ReconStatusRepo reconStatusRepo;


    public EntityResponse<?> getTransactionsForManualMatching(
            Date reconDate,
            Long moduleId,
            Long glMaintenanceId,
            Long sessionId,
            Pageable pageable
    ) {

        String formattedDate = null;
        if (reconDate != null) {
            formattedDate = new SimpleDateFormat("yyyy-MM-dd").format(reconDate);
        }

        List<Long> glIds = resolveManualMatchingGlIds(moduleId, glMaintenanceId);

        List<String> statuses = null;
        if (moduleId != null) {
            List<ReconStatus> reconStatuses = reconStatusRepo.findManualMatchingStatusesByModuleTypeId(moduleId);

            statuses = reconStatuses.stream()
                    .map(ReconStatus::getStatusName)
                    .toList();

            if (statuses.isEmpty()) {
                statuses = null;
            }
        }

        log.info("Recon statuses {}", statuses);
        log.info("GL IDS {}", glIds);

        Page<Transactions> page = analyticsRepository.findByReconDateAndGlIdsAndStatusesAndSourceAndSession(formattedDate, glIds, statuses, null, sessionId, pageable                );

        List<TransactionDTO> dtoList = page.getContent().stream()
                .map(dynamicAnalyticsService::convertToDTO)
                .toList();

        Map<String, Object> payload = new HashMap<>();
        payload.put("content", dtoList);
        payload.put("currentPage", page.getNumber());
        payload.put("totalItems", page.getTotalElements());
        payload.put("totalPages", page.getTotalPages());

        EntityResponse<Object> response = new EntityResponse<>();
        response.setStatusCode(HttpStatus.OK.value());
        response.setMessage(dtoList.isEmpty()
                ? "No transactions found."
                : "Transactions fetched successfully.");
        response.setEntity(payload);
        response.setReconDate(reconDate);

        return response;
    }

    private List<Long> resolveManualMatchingGlIds(Long moduleId, Long glMaintenanceId) {
        // Optional GL filter: if a GL is explicitly provided, use it directly.
        if (glMaintenanceId != null) {
            return List.of(glMaintenanceId);
        }

        // Fallback to existing module-based resolution.
        if (moduleId != null) {
            return dynamicAnalyticsService.resolveGlIds(moduleId, null);
        }

        // Keep existing "no filter" behavior when neither module nor GL is provided.
        return null;
    }

    @Transactional
    public void createManualMatchRequest(ManualMatchRequestDTO request) {
        String requestedBy = SecurityContextHolder.getContext().getAuthentication().getName();
        LocalDateTime now = LocalDateTime.now();

        for (TransactionPairDTO pair : request.getTransactionPairs()) {

            if (pair.getLeftTransactionId().equals(pair.getRightTransactionId())) {
                throw new IllegalArgumentException("A transaction cannot be matched to itself");
            }

            Transactions left = transactionsRepository.findById(pair.getLeftTransactionId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Transaction not found: " + pair.getLeftTransactionId()));

            Transactions right = transactionsRepository.findById(pair.getRightTransactionId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Transaction not found: " + pair.getRightTransactionId()));

            validateSameGlMaintenance(left, right);
            validateWithinGlTolerance(left, right);
            validateNotAlreadyInManualMatch(left);
            validateNotAlreadyInManualMatch(right);


            applyManualMatchRequest(left, right.getId(), request, requestedBy, now);

            applyManualMatchRequest(right, left.getId(), request, requestedBy, now);

            transactionsRepository.save(left);
            transactionsRepository.save(right);
        }
    }
    private void validateNotAlreadyInManualMatch(Transactions tx) {
        if (tx.getManualMatchStatus() != null &&
                tx.getManualMatchStatus() != ManualMatchStatus.REJECTED) {
            throw new IllegalStateException(
                    "Transaction already has a manual match request: " + tx.getId());
        }
    }

    private void validateSameGlMaintenance(Transactions left, Transactions right) {
        Long leftGlId = left.getGlMaintenance() != null ? left.getGlMaintenance().getId() : null;
        Long rightGlId = right.getGlMaintenance() != null ? right.getGlMaintenance().getId() : null;

        if (!Objects.equals(leftGlId, rightGlId)) {
            throw new IllegalArgumentException(
                    String.format(
                            "Transactions must belong to the same GL maintenance. Left transaction GL=%s, right transaction GL=%s",
                            leftGlId, rightGlId
                    )
            );
        }
    }

    private void validateWithinGlTolerance(Transactions left, Transactions right) {
        if (left.getTranAmount() == null || right.getTranAmount() == null) {
            throw new IllegalArgumentException(
                    String.format(
                            "Both transactions must have amounts for tolerance validation. Left amount=%s, right amount=%s",
                            left.getTranAmount(), right.getTranAmount()
                    )
            );
        }

        BigDecimal tolerance = left.getGlMaintenance() != null && left.getGlMaintenance().getTolerance() != null
                ? left.getGlMaintenance().getTolerance()
                : BigDecimal.ZERO;

        BigDecimal difference = left.getTranAmount()
                .subtract(right.getTranAmount())
                .abs();

        if (difference.compareTo(tolerance) > 0) {
            throw new IllegalArgumentException(
                    String.format(
                            "Transaction amounts exceed GL tolerance. Left amount=%s, right amount=%s, difference=%s, tolerance=%s",
                            left.getTranAmount(),
                            right.getTranAmount(),
                            difference,
                            tolerance
                    )
            );
        }
    }

    private void applyManualMatchRequest(
            Transactions tx,
            Long correspondingTxId,
            ManualMatchRequestDTO request,
            String requestedBy,
            LocalDateTime now
    ) {
        tx.setManualMatchStatus(ManualMatchStatus.PENDING);
        tx.setManualMatchReason(request.getReason());
        tx.setManualMatchAction(request.getManualMatchAction());
        tx.setManualMatchRequestedBy(requestedBy);
        tx.setManualMatchRequestedAt(now);
        tx.setCorrespondingManualMatchTransactionId(correspondingTxId);
        tx.setManualMatchReviewedBy(null);
        tx.setManualMatchReviewedAt(null);
    }


    @Transactional
    public void reviewManualMatches(ManualMatchReviewDTO request) {

        String reviewedBy = SecurityContextHolder.getContext()
                .getAuthentication()
                .getName();

        LocalDateTime now = LocalDateTime.now();
        Set<Long> processed = new HashSet<>();

        for (Long transactionId : request.getTransactionIds()) {

            if (!processed.add(transactionId)) {
                continue;
            }

            Transactions tx = transactionsRepository.findById(transactionId).orElseThrow(() -> new EntityNotFoundException("Transaction not found: " + transactionId));

            if (tx.getManualMatchStatus() != ManualMatchStatus.PENDING) {
                throw new IllegalStateException("Transaction not pending manual match: " + transactionId);
            }

            if (reviewedBy.equalsIgnoreCase(tx.getManualMatchRequestedBy())) {
                throw new IllegalStateException(
                        "Maker-checker violation: you cannot review a manual match you created");
            }

            Long counterpartId = tx.getCorrespondingManualMatchTransactionId();
            if (counterpartId == null) {
                throw new IllegalStateException("Transaction has no corresponding manual match: " + transactionId);
            }

            Transactions counterpart = transactionsRepository.findById(counterpartId).orElseThrow(() -> new EntityNotFoundException(
                            "Counterpart transaction not found: " + counterpartId));


            processed.add(counterpartId);

            if (!transactionId.equals(counterpart.getCorrespondingManualMatchTransactionId())) {
                throw new IllegalStateException("Manual match linkage broken for transaction: " + transactionId);
            }

            applyReview(tx, request, reviewedBy, now);
            applyReview(counterpart, request, reviewedBy, now);

            if (request.getDecision() == ManualMatchStatus.APPROVED && tx.getManualMatchAction() == ManualMatchAction.MATCH) {

                tx.setStatus(CONSTANTS.MATCH);
                counterpart.setStatus(CONSTANTS.MATCH);
            }else if( request.getDecision() == ManualMatchStatus.APPROVED && tx.getManualMatchAction() == ManualMatchAction.UNMATCH){

                tx.setStatus(CONSTANTS.EXCEPTION);
                tx.setMatchDate(null);
                counterpart.setStatus(CONSTANTS.EXCEPTION);
                counterpart.setMatchDate(null);

            }

//            if (request.getDecision() == ManualMatchStatus.REJECTED) {
//                tx.setCorrespondingManualMatchTransactionId(null);
//                counterpart.setCorrespondingManualMatchTransactionId(null);
//            }

            transactionsRepository.save(tx);
            transactionsRepository.save(counterpart);
        }
    }

    private void applyReview(
            Transactions tx,
            ManualMatchReviewDTO request,
            String reviewedBy,
            LocalDateTime now
    ) {
        tx.setManualMatchStatus(request.getDecision());
        tx.setManualMatchReviewedBy(reviewedBy);
        tx.setManualMatchReviewedAt(now);

        if (request.getComments() != null) {
            tx.setManualMatchReason(request.getComments());
        }
    }

    public EntityResponse<?> getPendingRecords(Date reconDate, Long moduleTypeId, ManualMatchStatus manualMatchStatus, Pageable pageable) {

        String formattedDate = null;
        if (reconDate != null) {
            formattedDate = new SimpleDateFormat("yyyy-MM-dd").format(reconDate);
        }
        List<Long> glMaintenanceIds = null;
        if (moduleTypeId != null) {
            glMaintenanceIds =
                    dynamicAnalyticsService.getGlMaintenanceIdsByModuleId(moduleTypeId);
        }


        Page<TransactionPairResponseDTO> page = transactionsRepository.findManualMatchPairsbyStatus(manualMatchStatus, reconDate, glMaintenanceIds, pageable);


        Map<String, Object> payload = new HashMap<>();
        payload.put("content", page.getContent());
        payload.put("currentPage", page.getNumber());
        payload.put("totalItems", page.getTotalElements());
        payload.put("totalPages", page.getTotalPages());

        EntityResponse<Object> response = new EntityResponse<>();
        response.setStatusCode(HttpStatus.OK.value());
        response.setMessage(page.getContent().isEmpty()
                ? "No transactions found."
                : "Transactions fetched successfully.");
        response.setEntity(payload);
        response.setReconDate(reconDate);

        return response;
    }

    public Page<TransactionMatchPairDTO> getTransactionPairs(Date reconDate, Long moduleTypeId, Pageable pageable) {

        List<Long> glMaintenanceIds = null;
        if (moduleTypeId != null) {
            glMaintenanceIds = dynamicAnalyticsService.getGlMaintenanceIdsByModuleId(moduleTypeId);
        }
        Page<Transactions> page;

        if (reconDate != null && glMaintenanceIds != null && !glMaintenanceIds.isEmpty()) {
            page = transactionsRepository.findMatchesWithRefsByReconDateAndGlMaintenanceIds(
                    reconDate, glMaintenanceIds, pageable
            );
        } else if (reconDate != null) {
            page = transactionsRepository.findMatchesWithRefsByReconDate(reconDate, pageable);
        } else if (glMaintenanceIds != null && !glMaintenanceIds.isEmpty()) {
            page = transactionsRepository.findMatchesWithRefsByGlMaintenanceIds(glMaintenanceIds, pageable);
        } else {
            page = transactionsRepository.findMatchesWithRefs(pageable);
        }

        Map<String, List<Transactions>> grouped = page.getContent()
                .stream()
                .collect(Collectors.groupingBy(t -> {
                    String a = t.getUniqueRef();
                    String b = t.getCorrespondingRef();
                    return a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a;
                }));

        List<TransactionMatchPairDTO> pairs = grouped.values().stream()
                .filter(list -> list.size() == 2)
                .map(list -> {
                    Transactions t1 = list.get(0);
                    Transactions t2 = list.get(1);

                    return new TransactionMatchPairDTO(
                            dynamicAnalyticsService.convertToDTO(t1),
                            dynamicAnalyticsService.convertToDTO(t2),
                            t1.getUniqueRef() // shared match ref
                    );
                })
                .collect(Collectors.toList());


        long totalPairs = page.getTotalElements() / 2;

        return new PageImpl<>(pairs, pageable, totalPairs);
    }



}
