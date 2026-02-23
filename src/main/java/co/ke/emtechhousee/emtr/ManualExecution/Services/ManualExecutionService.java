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
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsService;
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

            validateNotAlreadyInManualMatch(left);
            validateNotAlreadyInManualMatch(right);

            applyManualMatchRequest(
                    left,
                    right.getId(),
                    request,
                    requestedBy,
                    now
            );

            applyManualMatchRequest(
                    right,
                    left.getId(),
                    request,
                    requestedBy,
                    now
            );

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


        log.info("Manual match status {}", manualMatchStatus);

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
        String formattedDate = null;
        if (reconDate != null) {
            formattedDate = new SimpleDateFormat("yyyy-MM-dd").format(reconDate);
        }

        Page<Transactions> page = transactionsRepository.findMatchesWithRefs(formattedDate, glMaintenanceIds, pageable);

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