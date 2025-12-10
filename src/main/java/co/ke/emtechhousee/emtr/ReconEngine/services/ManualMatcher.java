package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.*;
import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
import co.ke.emtechhousee.emtr.ReconEngine.models.ManualMatchRequest;
import co.ke.emtechhousee.emtr.ReconEngine.models.ManualMatchTransaction;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.models.VarianceTracker;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.ManualMatchRequestRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.VarianceTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import jakarta.transaction.Transactional;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ManualMatcher {

    private final GlMaintenanceRepository glMaintenanceRepository;
    private final TransactionsRepository transactionsRepository;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final AuditTrailProvider auditTrailProvider;
    private final VarianceTrackerRepository varianceTrackerRepository;
    private final ManualMatchRequestRepository manualMatchRequestRepository;

    @Transactional(rollbackOn = Exception.class)
    public ManualMatchRequestDetailDto createManualMatchRequest(ManualMatchRequestDto request) {
        log.info("Creating manual match request for GL: {}", request.getGlId());
        GlMaintenance gl = glMaintenanceRepository.findById(request.getGlId())
                .orElseThrow(() -> new ResourceNotFoundException("GL not found"));

        List<Transactions> transactions = transactionsRepository.findAllById(request.getTransactionIds());
        if (transactions.isEmpty()) throw new ResourceNotFoundException("No Transactions found with provided Ids");

        List<Transactions> unmatchedTransactions = validateAndFilterTransactions(transactions, gl);
        // Group by source
        Map<SourceType, List<Transactions>> transactionsBySource = unmatchedTransactions.stream()
                .collect(Collectors.groupingBy(Transactions::getSource));

        List<Transactions> coreTxs = transactionsBySource.getOrDefault(SourceType.SOURCE, new ArrayList<>());
        List<Transactions> thirdPartyTxs = transactionsBySource.getOrDefault(SourceType.DESTINATION, new ArrayList<>());

        validateManualMatchRequest(coreTxs, thirdPartyTxs);

        ManualMatchValidationResult validationResult = validateAmounts(coreTxs, thirdPartyTxs, gl);
        if(!validationResult.isValid()) {
            throw new ResourceValidationException(validationResult.getErrorMessage());
        }

        ManualMatchRequest.MatchingType matchingType = determineMatchingType(coreTxs, thirdPartyTxs);
        checkForDuplicateRequests(unmatchedTransactions);

        ManualMatchRequest manualMatchRequest = ManualMatchRequest.builder()
                .glMaintenance(gl)
                .reconDate(getReconDate(unmatchedTransactions))
                .status(ManualMatchRequest.ManualMatchStatus.PENDING_APPROVAL)
                .reason(request.getReason())
                .createdBy(subsidiaryConfigImpl.getFullNameOrEmail())
                .coreTotal(validationResult.getCoreTotal())
                .thirdPartyTotal(validationResult.getThirdPartyTotal())
                .coreTransactionsCount(coreTxs.size())
                .thirdPartyTransactionsCount(thirdPartyTxs.size())
                .variance(validationResult.getVariance())
                .tolerance(validationResult.getTolerance())
                .matchingType(matchingType)
                .build();

        manualMatchRequest = manualMatchRequestRepository.save(manualMatchRequest);

        final ManualMatchRequest finalRequest = manualMatchRequest;
        List<ManualMatchTransaction> manualMatchTransactions = unmatchedTransactions.stream()
                .map(tx -> ManualMatchTransaction.builder()
                        .manualMatchRequest(finalRequest)
                        .transaction(tx)
                        .build())
                .collect(Collectors.toList());

        manualMatchRequest.setTransactions(manualMatchTransactions);
        manualMatchRequest = manualMatchRequestRepository.save(manualMatchRequest);

        auditTrailProvider.log("Manual Match Request", AuditEventType.CREATE, AuditEventStatus.SUCCESS,
                Map.of("requestId", manualMatchRequest.getId(),
                        "GL", gl.getGlName(),
                        "status", ManualMatchRequest.ManualMatchStatus.PENDING_APPROVAL,
                        "coreTransactions", coreTxs.size(),
                        "thirdPartyTransactions", thirdPartyTxs.size()),
                "Manual match request created by: " + subsidiaryConfigImpl.getFullNameOrEmail());
        
        return mapToDetailDto(manualMatchRequest);


    }

    @Transactional(rollbackOn = Exception.class)
    public ManualMatchRequestDetailDto reviewManualMatchRequest(ReviewManualMatchRequestDto reviewDto) {
        log.info("Reviewing manual match request: {}", reviewDto.getRequestId());

        ManualMatchRequest request = manualMatchRequestRepository.findById(reviewDto.getRequestId())
                .orElseThrow(() -> new ResourceNotFoundException("Manual match request not found"));

        if (request.getStatus() != ManualMatchRequest.ManualMatchStatus.PENDING_APPROVAL) {
            throw new ResourceValidationException(
                    String.format("Request is not pending approval. Current status: %s", request.getStatus()));
        }

        if (reviewDto.isApprove()) {
            request.setStatus(ManualMatchRequest.ManualMatchStatus.APPROVED);
            log.info("Manual match request {} approved by {}", request.getId(),
                    subsidiaryConfigImpl.getFullNameOrEmail());
        } else {
            request.setStatus(ManualMatchRequest.ManualMatchStatus.REJECTED);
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
    public ManualMatchResult executeManualMatch(Long requestId) {
        log.info("Executing manual match request: {}", requestId);

        ManualMatchRequest request = manualMatchRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Manual match request not found"));

        if (request.getStatus() != ManualMatchRequest.ManualMatchStatus.APPROVED) {
            throw new ResourceValidationException(
                    String.format("Request is not approved. Current status: %s", request.getStatus()));
        }

        List<Transactions> transactions = request.getTransactions().stream()
                .map(ManualMatchTransaction::getTransaction)
                .collect(Collectors.toList());

        Map<SourceType, List<Transactions>> transactionsBySource = transactions.stream()
                .collect(Collectors.groupingBy(Transactions::getSource));

        List<Transactions> coreTxs = transactionsBySource.getOrDefault(SourceType.SOURCE, new ArrayList<>());
        List<Transactions> thirdPartyTxs = transactionsBySource.getOrDefault(SourceType.DESTINATION, new ArrayList<>());

        Date matchDate = new Date();
        String description = String.format("Manually matched via request #%s. Reason: %s",
                request.getId(), request.getReason());

        markMatched(coreTxs, request.getGlMaintenance(), SourceType.SOURCE, matchDate, description);
        markMatched(thirdPartyTxs, request.getGlMaintenance(), SourceType.DESTINATION, matchDate, description);
        transactionsRepository.saveAll(transactions);

        updateVarianceTracking(request.getGlMaintenance(), coreTxs, thirdPartyTxs);
        request.setStatus(ManualMatchRequest.ManualMatchStatus.EXECUTED);
        manualMatchRequestRepository.save(request);

        auditTrailProvider.log("Manual Match Execution", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                Map.of("requestId", request.getId(),
                        "GL", request.getGlMaintenance().getGlName(),
                        "executedBy", subsidiaryConfigImpl.getFullNameOrEmail()),
                "Manual match executed successfully");

        return ManualMatchResult.builder()
                .glId(request.getGlMaintenance().getId())
                .glName(request.getGlMaintenance().getGlName())
                .matchedCoreTransactions(coreTxs.size())
                .matchedThirdPartyTransactions(thirdPartyTxs.size())
                .variance(request.getVariance().abs())
                .matchDate(matchDate)
                .matchedBy(subsidiaryConfigImpl.getFullNameOrEmail())
                .success(true)
                .message("Manual match executed successfully")
                .build();


    }

    public Page<ManualMatchRequestDetailDto> getMyRequests(Pageable pageable) {
        String currentUser = subsidiaryConfigImpl.getFullNameOrEmail();
        Page<ManualMatchRequest> requests = manualMatchRequestRepository.findByCreatedByAndStatus(
                currentUser, ManualMatchRequest.ManualMatchStatus.PENDING_APPROVAL, pageable);
        return requests.map(this::mapToDetailDto);
    }

    public Page<ManualMatchRequestDetailDto> getPendingRequests(Pageable pageable) {
        List<ManualMatchRequest.ManualMatchStatus> pendingStatuses = Arrays.asList(
                ManualMatchRequest.ManualMatchStatus.PENDING_APPROVAL
        );
        Page<ManualMatchRequest> requests = manualMatchRequestRepository.findByStatusIn(pendingStatuses, pageable);
        return requests.map(this::mapToDetailDto);
    }

    private ManualMatchRequestDetailDto mapToDetailDto(ManualMatchRequest manualMatchRequest) {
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

        return ManualMatchRequestDetailDto.builder()
                .id(manualMatchRequest.getId())
                .glId(manualMatchRequest.getGlMaintenance().getId())
                .glName(manualMatchRequest.getGlMaintenance().getGlName())
                .glNumber(manualMatchRequest.getGlMaintenance().getGlNumber())
                .reconDate(manualMatchRequest.getReconDate())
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

    private Date getReconDate(List<Transactions> unmatchedTransactions) {
        if(!unmatchedTransactions.isEmpty()) {
            return unmatchedTransactions.get(0).getReconDate();
        }
        throw new ResourceValidationException("No transactions provided");
    }

    private void checkForDuplicateRequests(List<Transactions> unmatchedTransactions) {
        List<Long> transactionIds = unmatchedTransactions.stream()
                .map(Transactions::getId)
                .collect(Collectors.toList());
        boolean exists = manualMatchRequestRepository.existsByTransactionIdsAndStatusNot(transactionIds, ManualMatchRequest.ManualMatchStatus.REJECTED);
        if (exists) {
            throw new ResourceValidationException("One or more transactions are already part of another pending or approved manual match request");
        }
    }

    private ManualMatchRequest.MatchingType determineMatchingType(List<Transactions> coreTxs, List<Transactions> thirdPartyTxs) {
        if (!coreTxs.isEmpty() && !thirdPartyTxs.isEmpty()) {
            return ManualMatchRequest.MatchingType.CROSS_SOURCE;
        } else if (!coreTxs.isEmpty()) {
            return ManualMatchRequest.MatchingType.CORE_TO_CORE;
        } else if (!thirdPartyTxs.isEmpty()) {
            return ManualMatchRequest.MatchingType.TP_TO_TP;
        }
        return ManualMatchRequest.MatchingType.MIXED;
    }

    private List<Transactions> validateAndFilterTransactions(List<Transactions> transactions, GlMaintenance gl) {
        List<Transactions> validTransactions = new ArrayList<>();
        List<String> invalidReasons = new ArrayList<>();

        for (Transactions tx : transactions) {
            if (tx.getGlMaintenance() == null || !tx.getGlMaintenance().getId().equals(gl.getId())) {
                invalidReasons.add(String.format("Transaction %s belongs to different GL", tx.getRrn()));
                continue;
            }

            if (tx.getReconDate() == null) {
                invalidReasons.add(String.format("Transaction %s has no recon date", tx.getRrn()));
                continue;
            }

            if ("Match".equals(tx.getStatus())) {
                invalidReasons.add(String.format("Transaction %s is already matched", tx.getRrn()));
                continue;
            }

            validTransactions.add(tx);
        }

        if (!invalidReasons.isEmpty()) {
            log.warn("Invalid transactions found: {}", String.join("; ", invalidReasons));
        }
        return validTransactions;
    }

    private void validateTransactionsForManualMatching(List<Transactions> transactions, GlMaintenance expectedGl) {
        List<Transactions> invalidTransactions = new ArrayList<>();

        for (Transactions tx : transactions) {
            if (tx.getGlMaintenance() == null || !tx.getGlMaintenance().getId().equals(expectedGl.getId())) {
                invalidTransactions.add(tx);
                continue;
            }

            if (tx.getReconDate() == null) {
                invalidTransactions.add(tx);
                continue;
            }

            if (!isValidStatusForManualMatching(tx.getStatus())) {
                invalidTransactions.add(tx);
            }
        }

        if (!invalidTransactions.isEmpty()) {
            String invalidIds = invalidTransactions.stream()
                    .map(Transactions::getRrn)
                    .map(Object::toString)
                    .collect(Collectors.joining(", "));
            throw new ResourceValidationException(
                    String.format("Transactions [%s] are not eligible for manual matching. " +
                                    "They may belong to different GLs, lack recon date, or have invalid status.",
                            invalidIds));
        }
    }

    private boolean isValidStatusForManualMatching(String status) {
        return !"Match".equals(status);
    }

    private void validateManualMatchRequest(List<Transactions> coreTransactions,
                                            List<Transactions> thirdPartyTransactions) {
        int totalTransactions = coreTransactions.size() + thirdPartyTransactions.size();

        if (totalTransactions < 2) {
            throw new ResourceValidationException("Manual matching requires at least 2 transactions");
        }

        boolean hasOnlyCore = !coreTransactions.isEmpty() && thirdPartyTransactions.isEmpty();
        boolean hasOnlyThirdParty = coreTransactions.isEmpty() && !thirdPartyTransactions.isEmpty();

        if (hasOnlyCore) {
            validateSameSourceTransactionTypes(coreTransactions, "Core");
        }

        if (hasOnlyThirdParty) {
            validateSameSourceTransactionTypes(thirdPartyTransactions, "ThirdParty");
        }
    }

    private void validateSameSourceTransactionTypes(List<Transactions> transactions, String sourceName) {
        boolean hasCredit = false;
        boolean hasDebit = false;

        for (Transactions tx : transactions) {
            String tranType = tx.getTranType();
            if (tranType != null) {
                if (tranType.toUpperCase().contains("C")) {
                    hasCredit = true;
                } else if (tranType.toUpperCase().contains("D")) {
                    hasDebit = true;
                }
            }
        }

        if (!(hasCredit && hasDebit)) {
            throw new ResourceValidationException(
                    String.format("%s vs %s matching requires both Credit (C) and Debit (D) transaction types",
                            sourceName, sourceName));
        }
    }

    private ManualMatchValidationResult validateAmounts(List<Transactions> coreTransactions,
                                                        List<Transactions> thirdPartyTransactions,
                                                        GlMaintenance gl) {

        boolean isSameSourceMatching = (coreTransactions.isEmpty() && !thirdPartyTransactions.isEmpty()) ||
                (!coreTransactions.isEmpty() && thirdPartyTransactions.isEmpty());

        BigDecimal coreTotal = calculateTotalAmount(coreTransactions, SourceType.SOURCE, isSameSourceMatching);
        BigDecimal thirdPartyTotal = calculateTotalAmount(thirdPartyTransactions, SourceType.DESTINATION, isSameSourceMatching);

        BigDecimal variance;
        String calculationDescription;

        if (isSameSourceMatching) {
            variance = coreTotal.add(thirdPartyTotal).abs();
            calculationDescription = String.format("Same-source matching. Net amount: %s",
                    coreTotal.add(thirdPartyTotal));
        } else {
            variance = coreTotal.subtract(thirdPartyTotal).abs();
            calculationDescription = String.format("Cross-source matching. Core net: %s, ThirdParty net: %s, Difference: %s",
                    coreTotal, thirdPartyTotal, coreTotal.subtract(thirdPartyTotal));
        }

        BigDecimal tolerance = gl.getTolerance() != null ? gl.getTolerance() : BigDecimal.ZERO;
        boolean isValid = variance.compareTo(tolerance) <= 0;

        log.info("Manual match validation: {}. Variance: {}, Tolerance: {}",
                calculationDescription, variance, tolerance);

        return ManualMatchValidationResult.builder()
                .isValid(isValid)
                .coreTotal(coreTotal)
                .thirdPartyTotal(thirdPartyTotal)
                .variance(variance)
                .tolerance(tolerance)
                .errorMessage(isValid ? null :
                        String.format("Amounts do not cancel out within tolerance. " +
                                        "Variance: %s, Tolerance: %s. %s",
                                variance, tolerance, calculationDescription))
                .build();
    }

    private BigDecimal calculateTotalAmount(List<Transactions> transactions,
                                            SourceType source,
                                            boolean isSameSourceMatching) {
        return transactions.stream()
                .map(tx -> {
                    BigDecimal amount = tx.getTranAmount();
                    String tranType = tx.getTranType();

                    if (amount == null) return BigDecimal.ZERO;

                    boolean isCredit = tranType != null && tranType.toUpperCase().contains("C");
                    boolean isDebit = tranType != null && tranType.toUpperCase().contains("D");

                    if (source == SourceType.SOURCE) {
                        return isCredit ? amount : (isDebit ? amount.negate() : BigDecimal.ZERO);
                    } else {
                        if (isSameSourceMatching) {
                            return isDebit ? amount : (isCredit ? amount.negate() : BigDecimal.ZERO);
                        } else {
                            return isCredit ? amount.negate() : (isDebit ? amount : BigDecimal.ZERO);
                        }
                    }
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);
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

    @Data
    @Builder
    private static class ManualMatchValidationResult {
        private boolean isValid;
        private BigDecimal coreTotal;
        private BigDecimal thirdPartyTotal;
        private BigDecimal variance;  // Absolute value of difference
        private BigDecimal tolerance;
        private String errorMessage;
    }
}