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




    @Transactional(rollbackOn = Exception.class)
    public ManualExecutionRequestDetailDto reviewManualMatchRequest(ReviewManualExecutionRequestDto reviewDto) {
        log.info("Reviewing manual match request: {}", reviewDto.getRequestId());

        ManualExecutionRequest request = manualMatchRequestRepository.findById(reviewDto.getRequestId())
                .orElseThrow(() -> new ResourceNotFoundException("Manual match request not found"));

        if (request.getStatus() != ManualExecutionRequest.ManualMatchStatus.PENDING_APPROVAL) {
            throw new ResourceValidationException(
                    String.format("Request is not pending approval. Current status: %s", request.getStatus()));
        }

        if (reviewDto.isApprove()) {
            request.setStatus(ManualExecutionRequest.ManualMatchStatus.APPROVED);
            log.info("Manual match request {} approved by {}", request.getId(),
                    subsidiaryConfigImpl.getFullNameOrEmail());
        } else {
            request.setStatus(ManualExecutionRequest.ManualMatchStatus.REJECTED);
            log.info("Manual match request {} rejected by {}", request.getId(),
                    subsidiaryConfigImpl.getFullNameOrEmail());
        }

        request.setReviewedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        request.setReviewedAt(new Date());
        request.setReviewComments(reviewDto.getReviewComments());

        request = manualMatchRequestRepository.save(request);

        auditTrailProvider.log("Manual Match Review", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                Map.of("requestId", request.getId(),
                        "GL", request.getGlMaintenance().getGlName(),
                        "status", request.getStatus(),
                        "reviewedBy", request.getReviewedBy()),
                String.format("Manual match request %s by: %s",
                        reviewDto.isApprove() ? "approved" : "rejected",
                        subsidiaryConfigImpl.getFullNameOrEmail()));

        return mapToDetailDto(request);
    }

    @Transactional(rollbackOn = Exception.class)
    public void executeManualMatch(Long requestId) {
        log.info("Executing manual match request: {}", requestId);

        ManualExecutionRequest request = manualMatchRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Manual match request not found"));

        if (request.getStatus() != ManualExecutionRequest.ManualMatchStatus.APPROVED) {
            throw new ResourceValidationException(
                    String.format("Request is not approved. Current status: %s", request.getStatus()));
        }

        List<Transactions> transactions = request.getTransactions().stream()
                .map(ManualExecutionTransaction::getTransaction)
                .collect(Collectors.toList());

        Map<SourceType, List<Transactions>> transactionsBySource = transactions.stream()
                .collect(Collectors.groupingBy(Transactions::getSource));

        List<Transactions> coreTxs = transactionsBySource.getOrDefault(SourceType.SOURCE, new ArrayList<>());
        List<Transactions> thirdPartyTxs = transactionsBySource.getOrDefault(SourceType.DESTINATION, new ArrayList<>());

        if (request.getAction() == ManualExecutionRequest.ActionType.MATCH) {
            Date matchDate = new Date();
            String description = String.format("Manually matched via request #%s. Reason: %s",
                    request.getId(), request.getReason());

            markMatched(coreTxs, request.getGlMaintenance(), SourceType.SOURCE, matchDate, description);
            markMatched(thirdPartyTxs, request.getGlMaintenance(), SourceType.DESTINATION, matchDate, description);
            transactionsRepository.saveAll(transactions);

            updateVarianceTracking(request.getGlMaintenance(), coreTxs, thirdPartyTxs);

            auditTrailProvider.log("Manual Match Execution", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                    Map.of("requestId", request.getId(),
                            "GL", request.getGlMaintenance().getGlName(),
                            "action", request.getAction(),
                            "executedBy", subsidiaryConfigImpl.getFullNameOrEmail()),
                    "Manual match executed successfully");
        } else if (request.getAction() == ManualExecutionRequest.ActionType.UNMATCH) {
            Date now = new Date();
            for (Transactions tx : transactions) {
                tx.setStatus("Exception");
                tx.setMatchDate(null);
                String note = String.format("UNMATCHED (manual) | Request #%s | Reason: %s | By: %s | At: %s",
                        request.getId(), request.getReason(), subsidiaryConfigImpl.getFullNameOrEmail(), now);
                String existing = tx.getDescription();
                tx.setDescription((existing == null || existing.isBlank()) ? note : existing + "\n" + note);
            }
            transactionsRepository.saveAll(transactions);

            updateVarianceTrackingReverse(request.getGlMaintenance(), coreTxs, thirdPartyTxs);

            auditTrailProvider.log("Manual Unmatch Execution", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                    Map.of("requestId", request.getId(),
                            "GL", request.getGlMaintenance().getGlName(),
                            "action", request.getAction(),
                            "executedBy", subsidiaryConfigImpl.getFullNameOrEmail()),
                    "Manual unmatch executed successfully");
        } else if (request.getAction() == ManualExecutionRequest.ActionType.VERIFY) {
            Date now = new Date();
            for (Transactions tx : transactions) {
                tx.verifyException(subsidiaryConfigImpl.getFullNameOrEmail());
                String note = String.format("VERIFIED (manual) | Request #%s | Reason: %s | By: %s | At: %s",
                        request.getId(), request.getReason(), subsidiaryConfigImpl.getFullNameOrEmail(), now);
                String existing = tx.getDescription();
                tx.setDescription((existing == null || existing.isBlank()) ? note : existing + "\n" + note);
            }
            transactionsRepository.saveAll(transactions);

            auditTrailProvider.log("Manual Verify Execution", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                    Map.of("requestId", request.getId(),
                            "GL", request.getGlMaintenance().getGlName(),
                            "action", request.getAction(),
                            "executedBy", subsidiaryConfigImpl.getFullNameOrEmail()),
                    "Manual verify executed successfully");
        } else if (request.getAction() == ManualExecutionRequest.ActionType.UNVERIFY) {
            Date now = new Date();
            for (Transactions tx : transactions) {
                tx.unverifyException(subsidiaryConfigImpl.getFullNameOrEmail());
                String note = String.format("UNVERIFIED (manual) | Request #%s | Reason: %s | By: %s | At: %s",
                        request.getId(), request.getReason(), subsidiaryConfigImpl.getFullNameOrEmail(), now);
                String existing = tx.getDescription();
                tx.setDescription((existing == null || existing.isBlank()) ? note : existing + "\n" + note);
            }
            transactionsRepository.saveAll(transactions);

            auditTrailProvider.log("Manual Unverify Execution", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                    Map.of("requestId", request.getId(),
                            "GL", request.getGlMaintenance().getGlName(),
                            "action", request.getAction(),
                            "executedBy", subsidiaryConfigImpl.getFullNameOrEmail()),
                    "Manual unverify executed successfully");
        }

        request.setStatus(ManualExecutionRequest.ManualMatchStatus.EXECUTED);
        manualMatchRequestRepository.save(request);

        
    }

    private ManualExecutionRequestDetailDto mapToDetailDto(ManualExecutionRequest manualMatchRequest) {
        List<TransactionDetailDto> transactionDetaildtos = manualMatchRequest.getTransactions().stream()
                .map(mmt -> {
                    Transactions tx = mmt.getTransaction();
                    return TransactionDetailDto.builder()
                            .transactionId(tx.getId())
                            .rrn(tx.getRrn())
                            .tranId(tx.getTranId())
                            .tranAmount(tx.getTranAmount())
                            .tranType(tx.getTranType())
                            .statementAccount(tx.getStatementAccount())
                            .glAccount(tx.getGlAccount())
                            .customerAccount(tx.getCustomerAccount())
                            .source(tx.getSource())
                            .transactionDate(tx.getTranDate())
                            .status(tx.getStatus())
                            .build();
                })
                .collect(Collectors.toList());

        return ManualExecutionRequestDetailDto.builder()
                .id(manualMatchRequest.getId())
                .glId(manualMatchRequest.getGlMaintenance().getId())
                .glName(manualMatchRequest.getGlMaintenance().getGlName())
                .glNumber(manualMatchRequest.getGlMaintenance().getGlNumber())
                .reconDate(manualMatchRequest.getReconDate())
                .action(manualMatchRequest.getAction())
                .status(manualMatchRequest.getStatus())
                .reason(manualMatchRequest.getReason())
                .createdBy(manualMatchRequest.getCreatedBy())
                .createdAt(manualMatchRequest.getCreatedAt())
                .reviewedBy(manualMatchRequest.getReviewedBy())
                .reviewedAt(manualMatchRequest.getReviewedAt())
                .reviewComments(manualMatchRequest.getReviewComments())
                .coreTotal(manualMatchRequest.getCoreTotal())
                .thirdPartyTotal(manualMatchRequest.getThirdPartyTotal())
                .coreTransactionCount(manualMatchRequest.getCoreTransactionsCount())
                .thirdPartyTransactionCount(manualMatchRequest.getThirdPartyTransactionsCount())
                .variance(manualMatchRequest.getVariance())
                .tolerance(manualMatchRequest.getTolerance())
                .matchingType(manualMatchRequest.getMatchingType())
                .transactions(transactionDetaildtos)
                .build();
    }



    private void markMatched(List<Transactions> transactions, GlMaintenance gl,
                             SourceType sourceType, Date matchDate, String description) {
        for (Transactions tx : transactions) {
            tx.setStatus("Match");
            tx.setGlMaintenance(gl);
            tx.setSource(sourceType);
            tx.setMatchDate(matchDate);
            tx.setDescription(description);
            tx.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        }
    }

    private void updateVarianceTracking(GlMaintenance gl,
                                        List<Transactions> coreTransactions,
                                        List<Transactions> thirdPartyTransactions) {
        Date reconDate = null;
        if (!coreTransactions.isEmpty()) {
            reconDate = coreTransactions.get(0).getReconDate();
        } else if (!thirdPartyTransactions.isEmpty()) {
            reconDate = thirdPartyTransactions.get(0).getReconDate();
        }

        if (reconDate == null) {
            log.warn("Cannot update variance tracking: no recon date found");
            return;
        }

        boolean isSameSourceMatching = (coreTransactions.isEmpty() && !thirdPartyTransactions.isEmpty()) ||
                (!coreTransactions.isEmpty() && thirdPartyTransactions.isEmpty());


        BigDecimal totalCredits = BigDecimal.ZERO;
        BigDecimal totalDebits = BigDecimal.ZERO;

        for (Transactions tx : coreTransactions) {
            BigDecimal amount = tx.getTranAmount();
            if (amount != null && tx.getTranType() != null) {
                if (tx.getTranType().toUpperCase().contains("C")) {
                    totalCredits = totalCredits.add(amount);
                } else if (tx.getTranType().toUpperCase().contains("D")) {
                    totalDebits = totalDebits.add(amount);
                }
            }
        }

        for (Transactions tx : thirdPartyTransactions) {
            BigDecimal amount = tx.getTranAmount();
            if (amount != null && tx.getTranType() != null) {
                if (isSameSourceMatching) {
                    if (tx.getTranType().toUpperCase().contains("C")) {
                        totalCredits = totalCredits.add(amount);
                    } else if (tx.getTranType().toUpperCase().contains("D")) {
                        totalDebits = totalDebits.add(amount);
                    }
                } else {
                    if (tx.getTranType().toUpperCase().contains("C")) {
                        totalDebits = totalDebits.add(amount);
                    } else if (tx.getTranType().toUpperCase().contains("D")) {
                        totalCredits = totalCredits.add(amount);
                    }
                }
            }
        }

        Optional<VarianceTracker> existingTracker = varianceTrackerRepository
                .findByGlMaintenanceAndReconDate(gl, reconDate);

        if (existingTracker.isPresent()) {
            VarianceTracker tracker = existingTracker.get();
            tracker.setTotalCredits(tracker.getTotalCredits().add(totalCredits));
            tracker.setTotalDebits(tracker.getTotalDebits().add(totalDebits));
            tracker.setVariance(tracker.getTotalCredits().subtract(tracker.getTotalDebits()));
            varianceTrackerRepository.save(tracker);
        } else {
            BigDecimal variance = totalCredits.subtract(totalDebits);

            VarianceTracker tracker = VarianceTracker.builder()
                    .glMaintenance(gl)
                    .reconDate(reconDate)
                    .totalCredits(totalCredits)
                    .totalDebits(totalDebits)
                    .variance(variance)
                    .build();
            varianceTrackerRepository.save(tracker);
        }

        log.info("Updated variance tracking for GL {} on date {}. Credits: {}, Debits: {}, Variance: {}",
                gl.getGlName(), reconDate, totalCredits, totalDebits, totalCredits.subtract(totalDebits));
    }

    private void updateVarianceTrackingReverse(GlMaintenance gl,
                                               List<Transactions> coreTransactions,
                                               List<Transactions> thirdPartyTransactions) {
        Date reconDate = null;
        if (!coreTransactions.isEmpty()) {
            reconDate = coreTransactions.get(0).getReconDate();
        } else if (!thirdPartyTransactions.isEmpty()) {
            reconDate = thirdPartyTransactions.get(0).getReconDate();
        }

        if (reconDate == null) {
            log.warn("Cannot reverse variance tracking: no recon date found");
            return;
        }

        boolean isSameSourceMatching = (coreTransactions.isEmpty() && !thirdPartyTransactions.isEmpty()) ||
                (!coreTransactions.isEmpty() && thirdPartyTransactions.isEmpty());

        BigDecimal totalCredits = BigDecimal.ZERO;
        BigDecimal totalDebits = BigDecimal.ZERO;

        for (Transactions tx : coreTransactions) {
            BigDecimal amount = tx.getTranAmount();
            if (amount != null && tx.getTranType() != null) {
                if (tx.getTranType().toUpperCase().contains("C")) {
                    totalCredits = totalCredits.add(amount);
                } else if (tx.getTranType().toUpperCase().contains("D")) {
                    totalDebits = totalDebits.add(amount);
                }
            }
        }

        for (Transactions tx : thirdPartyTransactions) {
            BigDecimal amount = tx.getTranAmount();
            if (amount != null && tx.getTranType() != null) {
                if (isSameSourceMatching) {
                    if (tx.getTranType().toUpperCase().contains("C")) {
                        totalCredits = totalCredits.add(amount);
                    } else if (tx.getTranType().toUpperCase().contains("D")) {
                        totalDebits = totalDebits.add(amount);
                    }
                } else {
                    if (tx.getTranType().toUpperCase().contains("C")) {
                        totalDebits = totalDebits.add(amount);
                    } else if (tx.getTranType().toUpperCase().contains("D")) {
                        totalCredits = totalCredits.add(amount);
                    }
                }
            }
        }

        Optional<VarianceTracker> existingTracker = varianceTrackerRepository
                .findByGlMaintenanceAndReconDate(gl, reconDate);

        if (existingTracker.isPresent()) {
            VarianceTracker tracker = existingTracker.get();
            tracker.setTotalCredits(tracker.getTotalCredits().subtract(totalCredits));
            tracker.setTotalDebits(tracker.getTotalDebits().subtract(totalDebits));
            tracker.setVariance(tracker.getTotalCredits().subtract(tracker.getTotalDebits()));
            varianceTrackerRepository.save(tracker);
        } else {
            BigDecimal variance = totalCredits.subtract(totalDebits).negate();

            VarianceTracker tracker = VarianceTracker.builder()
                    .glMaintenance(gl)
                    .reconDate(reconDate)
                    .totalCredits(totalCredits.negate())
                    .totalDebits(totalDebits.negate())
                    .variance(variance)
                    .build();
            varianceTrackerRepository.save(tracker);
        }

        log.info("Reversed variance tracking for GL {} on date {}. Credits-: {}, Debits-: {}, Variance: {}",
                gl.getGlName(), reconDate, totalCredits, totalDebits,
                totalCredits.negate().subtract(totalDebits.negate()));
    }

    public Page<ManualExecutionRequestDetailDto> getRequests(Long glId,
                                                             Date reconDate,
                                                             ManualExecutionRequest.ManualMatchStatus status,
                                                             ManualExecutionRequest.ActionType action,
                                                             Pageable pageable) {

        Page<ManualExecutionRequest> requests = manualMatchRequestRepository.findByFilters(
                glId, reconDate, status, action, pageable);

        return requests.map(this::mapToDetailDto);
    }

    public Map<String, Long> getAnalyticsCounts(Long glId, Date reconDate, ManualExecutionRequest.ActionType action) {
        Map<String, Long> counts = new HashMap<>();
        counts.put("pendingApproval", countRequests(glId, reconDate,
                ManualExecutionRequest.ManualMatchStatus.PENDING_APPROVAL, action));

        counts.put("approved", countRequests(glId, reconDate,
                ManualExecutionRequest.ManualMatchStatus.APPROVED, action));

        counts.put("rejected", countRequests(glId, reconDate,
                ManualExecutionRequest.ManualMatchStatus.REJECTED, action));

        counts.put("executed", countRequests(glId, reconDate,
                ManualExecutionRequest.ManualMatchStatus.EXECUTED, action));

        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        counts.put("total", total);

        return counts;
    }

    private long countRequests(Long glId, Date reconDate, ManualExecutionRequest.ManualMatchStatus status, ManualExecutionRequest.ActionType action) {
        return manualMatchRequestRepository.countByGlMaintenanceIdAndReconDateAndStatusAndAction(
                glId, reconDate, status, action);
    }

    @Data
    @Builder
    private static class ManualExecutionValidationResult {
        private boolean isValid;
        private BigDecimal coreTotal;
        private BigDecimal thirdPartyTotal;
        private BigDecimal variance;  // Absolute value of difference
        private BigDecimal tolerance;
        private String errorMessage;
    }
}