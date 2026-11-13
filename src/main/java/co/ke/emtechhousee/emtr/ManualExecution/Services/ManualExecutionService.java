package co.ke.emtechhousee.emtr.ManualExecution.Services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.ManualExecution.DTO.*;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchAction;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchReviewDTO;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchStatus;
import co.ke.emtechhousee.emtr.ReconEngine.models.NewOutstandingTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.ManualExecutionRequestRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.MatchVarianceTrackerRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.OutstandingTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsService;
import co.ke.emtechhousee.emtr.Utils.Analytics.TransactionDTO;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.MakerCheckerFailException;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.criteria.JoinType;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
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
    private static final Map<String, String> MANUAL_MATCH_SORT_FIELDS = Map.ofEntries(
            Map.entry("id", "id"),
            Map.entry("source", "source"),
            Map.entry("rrn", "rrn"),
            Map.entry("tranType", "tranType"),
            Map.entry("amount", "tranAmount"),
            Map.entry("tranAmount", "tranAmount"),
            Map.entry("tranParticular", "tranParticular"),
            Map.entry("status", "status"),
            Map.entry("tranId", "tranId"),
            Map.entry("refNum", "refNum"),
            Map.entry("reconDate", "reconDate"),
            Map.entry("tranDate", "tranDate"),
            Map.entry("valueDate", "valueDate"),
            Map.entry("glName", "glMaintenance.glName"),
            Map.entry("glNumber", "glMaintenance.glNumber"),
            Map.entry("sessionName", "session.sessionName")
    );

    private final GlMaintenanceRepository glMaintenanceRepository;
    private final TransactionsRepository transactionsRepository;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final AuditTrailProvider auditTrailProvider;
    private final MatchVarianceTrackerRepository matchVarianceTrackerRepository;
    private final ManualExecutionRequestRepository manualMatchRequestRepository;
    private final DynamicAnalyticsService dynamicAnalyticsService;
    private final DynamicAnalyticsRepository analyticsRepository;
    private final ReconStatusRepo reconStatusRepo;
    private final ReconMgtService reconMgtService;
    private final OutstandingTrackerRepository outstandingTrackerRepository;


    public EntityResponse<?> getTransactionsForManualMatching(
            Date reconDate,
            Long moduleId,
            Long glMaintenanceId,
            Long sessionId,
            Pageable pageable,
            String sortFields,
            String sortDirection,
            String searchTerm
    ) {

        String formattedDate = null;
        if (reconDate != null) {
            formattedDate = new SimpleDateFormat("yyyy-MM-dd").format(reconDate);
        }

        List<Long> glIds = resolveManualMatchingGlIds(moduleId, glMaintenanceId);

        List<String> statuses = null;
        if (moduleId != null) {
            List<ReconStatus> reconStatuses = reconStatusRepo.findManualMatchingStatusesByModuleTypeId(moduleId);
            log.info("Statuses collected size {}", reconStatuses.size());

            statuses = reconStatuses.stream()
                    .map(ReconStatus::getStatusName)
                    .toList();

            if (statuses.isEmpty()) {
                statuses = null;
            }
        }

        log.info("Recon statuses {}", statuses);
        log.info("GL IDS {}", glIds);

        Pageable sortedPageable = applyManualMatchingSort(pageable, sortFields, sortDirection);
        List<String> searchTerms = normalizeSearchTerms(searchTerm);
        Page<Transactions> page = searchTerms.size() > 1
                ? analyticsRepository.findAll(
                        buildManualMatchingSpecification(reconDate, glIds, statuses, sessionId, searchTerms),
                        withoutExplicitNullPrecedence(sortedPageable)
                )
                : analyticsRepository.findByReconDateAndGlIdsAndStatusesAndSourceAndSession(
                        formattedDate,
                        glIds,
                        statuses,
                        null,
                        sessionId,
                        searchTerms.isEmpty() ? "" : searchTerms.getFirst(),
                        sortedPageable
                );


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

    private Pageable applyManualMatchingSort(Pageable pageable, String sortFields, String sortDirection) {
        Sort sort = buildManualMatchingSort(sortFields, sortDirection);
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }

    private Pageable withoutExplicitNullPrecedence(Pageable pageable) {
        Sort criteriaCompatibleSort = Sort.by(
                pageable.getSort().stream()
                        .map(order -> order.with(Sort.NullHandling.NATIVE))
                        .toList()
        );
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), criteriaCompatibleSort);
    }

    private List<String> normalizeSearchTerms(String searchTerm) {
        if (searchTerm == null || searchTerm.isBlank()) {
            return List.of();
        }
        return Arrays.stream(searchTerm.split(","))
                .map(String::trim)
                .filter(term -> !term.isBlank())
                .map(term -> term.toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    private Specification<Transactions> buildManualMatchingSpecification(
            Date reconDate,
            List<Long> glIds,
            List<String> statuses,
            Long sessionId,
            List<String> searchTerms
    ) {
        return (root, query, cb) -> {
            // The original repository query uses JOIN FETCH. Preserve that behavior for
            // the page-content query because DTO conversion reads these lazy relations.
            // Fetches must not be added to the generated count query.
            if (query.getResultType() != Long.class && query.getResultType() != long.class) {
                root.fetch("glMaintenance", JoinType.INNER).fetch("moduleType", JoinType.INNER);
                root.fetch("moduleType", JoinType.INNER);
                root.fetch("session", JoinType.LEFT);
            }

            var gl = root.join("glMaintenance", JoinType.INNER);
            var session = root.join("session", JoinType.LEFT);

            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            predicates.add(cb.lessThanOrEqualTo(root.get("reconDate"), reconDate));
            predicates.add(gl.get("id").in(glIds));
            if (statuses != null && !statuses.isEmpty()) {
                predicates.add(root.get("status").in(statuses));
            }
            predicates.add(cb.or(
                    cb.isNull(root.get("manualMatchStatus")),
                    cb.notEqual(root.get("manualMatchStatus"), ManualMatchStatus.PENDING)
            ));
            if (sessionId != null) {
                predicates.add(cb.equal(session.get("id"), sessionId));
            }

            List<jakarta.persistence.criteria.Predicate> termMatches = new ArrayList<>();
            for (String term : searchTerms) {
                String pattern = "%" + term + "%";
                List<jakarta.persistence.criteria.Predicate> fieldMatches = new ArrayList<>(List.of(
                        cb.like(cb.lower(root.get("rrn")), pattern),
                        cb.like(cb.lower(root.get("tranType")), pattern),
                        cb.like(cb.lower(root.get("tranParticular")), pattern),
                        cb.like(cb.lower(root.get("status")), pattern),
                        cb.like(cb.lower(root.get("tranId")), pattern),
                        cb.like(cb.lower(root.get("refNum")), pattern),
                        cb.like(cb.lower(gl.get("glName")), pattern),
                        cb.like(cb.lower(gl.get("glNumber")), pattern),
                        cb.like(cb.lower(root.get("source").as(String.class)), pattern),
                        cb.like(cb.lower(session.get("sessionName")), pattern)
                ));

                try {
                    fieldMatches.add(cb.equal(root.get("tranAmount"), new BigDecimal(term)));
                } catch (NumberFormatException ignored) {
                    // Not an amount search term.
                }

                try {
                    java.sql.Date date = java.sql.Date.valueOf(term);
                    fieldMatches.add(cb.equal(root.get("reconDate"), date));
                    fieldMatches.add(cb.equal(root.get("tranDate"), date));
                    fieldMatches.add(cb.equal(root.get("valueDate"), date));
                } catch (IllegalArgumentException ignored) {
                    // Not an ISO date search term.
                }

                termMatches.add(cb.or(fieldMatches.toArray(jakarta.persistence.criteria.Predicate[]::new)));
            }
            predicates.add(cb.or(termMatches.toArray(jakarta.persistence.criteria.Predicate[]::new)));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    private Sort buildManualMatchingSort(String sortFields, String sortDirection) {
        if (sortFields == null || sortFields.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "tranAmount");
        }

        Sort.Direction direction = "desc".equalsIgnoreCase(sortDirection) ? Sort.Direction.DESC : Sort.Direction.ASC;
        List<Sort.Order> orders = Arrays.stream(sortFields.split(","))
                .map(String::trim)
                .filter(field -> !field.isBlank())
                .map(MANUAL_MATCH_SORT_FIELDS::get)
                .filter(Objects::nonNull)
                .distinct()
                .map(field -> new Sort.Order(direction, field).nullsLast())
                .toList();

        return orders.isEmpty()
                ? Sort.by(Sort.Direction.DESC, "tranAmount")
                : Sort.by(orders);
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

        return null;
    }

    @Transactional
    public void createManualMatchRequest(ManualMatchRequestDTO request) {
        String requestedBy = SecurityContextHolder.getContext().getAuthentication().getName();
        LocalDateTime now = LocalDateTime.now();
        String batchId = UUID.randomUUID().toString();

        List<TransactionPairDTO> requestedPairs = new ArrayList<>();
        if (request.getTransactionPairs() != null) {
            requestedPairs.addAll(request.getTransactionPairs());
        }
        if (request.getTransactionIds() != null) {
            request.getTransactionIds().stream()
                    .filter(Objects::nonNull)
                    .forEach(txId -> requestedPairs.add(TransactionPairDTO.builder()
                            .leftTransactionId(txId)
                            .rightTransactionId(null)
                            .build()));
        }

        if (requestedPairs.isEmpty()) {
            throw new IllegalArgumentException("No transactions supplied for manual match request");
        }

        validateManyToManyVarianceThresholdIfRequired(requestedPairs);

        for (TransactionPairDTO pair : requestedPairs) {
            if (pair.getLeftTransactionId() == null) {
                throw new IllegalArgumentException("Left transaction id is required");
            }

            Transactions left = transactionsRepository.findById(pair.getLeftTransactionId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Transaction not found: " + pair.getLeftTransactionId()));
            boolean manualManyToManyEnabled = isManualManyToManyEnabled(left);
            Long rightTransactionId = pair.getRightTransactionId();

            if (rightTransactionId == null) {
                if (!manualManyToManyEnabled) {
                    throw new IllegalArgumentException(
                            "Right transaction id is required unless module has Many-to-Many (Manual) enabled");
                }

                validateNotAlreadyInManualMatch(left);
                applyManualMatchRequest(left, null, batchId, request, requestedBy, now);
                transactionsRepository.save(left);
                continue;
            }

            if (pair.getLeftTransactionId().equals(rightTransactionId)) {
                throw new IllegalArgumentException("A transaction cannot be matched to itself");
            }

            Transactions right = transactionsRepository.findById(rightTransactionId)
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Transaction not found: " + rightTransactionId));
            validateSameGlMaintenance(left, right);
            validateWithinGlTolerance(left, right);
            validateNotAlreadyInManualMatch(left);
            validateNotAlreadyInManualMatch(right);


            applyManualMatchRequest(left, right.getId(), batchId, request, requestedBy, now);

            applyManualMatchRequest(right, left.getId(), batchId, request, requestedBy, now);

            transactionsRepository.save(left);
            transactionsRepository.save(right);
        }
    }

    private void validateManyToManyVarianceThresholdIfRequired(List<TransactionPairDTO> requestedPairs) {
        if (requestedPairs == null || requestedPairs.isEmpty()) {
            return;
        }

        List<Transactions> manyToManySelections = requestedPairs.stream()
                .filter(Objects::nonNull)
                .filter(pair -> pair.getLeftTransactionId() != null && pair.getRightTransactionId() == null)
                .map(pair -> transactionsRepository.findById(pair.getLeftTransactionId())
                        .orElseThrow(() -> new EntityNotFoundException("Transaction not found: " + pair.getLeftTransactionId())))
                .filter(this::isManualManyToManyEnabled)
                .toList();

        if (manyToManySelections.isEmpty()) {
            return;
        }

        Map<Long, List<Transactions>> selectionsByGl = manyToManySelections.stream()
                .collect(Collectors.groupingBy(tx -> tx.getGlMaintenance() != null ? tx.getGlMaintenance().getId() : -1L));

        for (Map.Entry<Long, List<Transactions>> entry : selectionsByGl.entrySet()) {
            List<Transactions> txs = entry.getValue();
            if (txs.isEmpty()) {
                continue;
            }

            Transactions referenceTx = txs.get(0);
            if (!isVarianceCheckEnabled(referenceTx)) {
                continue;
            }

            BigDecimal tolerance = referenceTx.getGlMaintenance() != null && referenceTx.getGlMaintenance().getTolerance() != null
                    ? referenceTx.getGlMaintenance().getTolerance().abs()
                    : BigDecimal.ZERO;

            BigDecimal net = txs.stream()
                    .map(tx -> {
                        BigDecimal amount = tx.getTranAmount() != null ? tx.getTranAmount() : BigDecimal.ZERO;
                        String tranType = tx.getTranType() == null ? "" : tx.getTranType().trim().toUpperCase(Locale.ROOT);
                        if ("D".equals(tranType)) {
                            return amount.negate();
                        }
                        return amount;
                    })
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (net.abs().compareTo(tolerance) > 0) {
                throw new IllegalArgumentException(
                        String.format(
                                "Many-to-many manual matching failed variance check. C-D=%s exceeds tolerance=%s for GL=%s",
                                net.toPlainString(),
                                tolerance.toPlainString(),
                                referenceTx.getGlMaintenance() != null ? referenceTx.getGlMaintenance().getGlNumber() : "N/A"
                        )
                );
            }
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
            String batchId,
            ManualMatchRequestDTO request,
            String requestedBy,
            LocalDateTime now
    ) {
        tx.setManualMatchStatus(ManualMatchStatus.PENDING);
        tx.setManualMatchReason(request.getReason());
        tx.setManualMatchAction(request.getManualMatchAction());
        tx.setManualMatchRequestedBy(requestedBy);
        tx.setManualMatchRequestedAt(now);
        
        // Parse and set the manual match recon date
        if (request.getManualMatchReconDate() != null && !request.getManualMatchReconDate().isEmpty()) {
            try {
                SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
                Date reconDate = dateFormat.parse(request.getManualMatchReconDate());
                LocalDateTime reconDatetime = new java.sql.Timestamp(reconDate.getTime()).toLocalDateTime();
                tx.setManualMatchReconDate(reconDatetime);
            } catch (Exception e) {
                log.warn("Failed to parse manual match recon date: {}", request.getManualMatchReconDate(), e);
            }
        }

        tx.setManualMatchBatchId(batchId);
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
        Set<GlAnalyticsScope> touchedScopes = new HashSet<>();

        for (Long transactionId : request.getTransactionIds()) {

            if (!processed.add(transactionId)) {
                continue;
            }

            Transactions tx = transactionsRepository.findById(transactionId).orElseThrow(() -> new EntityNotFoundException("Transaction not found: " + transactionId));
            if (tx.getManualMatchStatus() != ManualMatchStatus.PENDING) {
                throw new IllegalStateException("Transaction not pending manual match: " + transactionId);
            }

            if (reviewedBy.equalsIgnoreCase(tx.getManualMatchRequestedBy())) {
                throw new MakerCheckerFailException();
            }

            Long counterpartId = tx.getCorrespondingManualMatchTransactionId();
            if (counterpartId == null) {
                applyReview(tx, request, reviewedBy, now);
                if (request.getDecision() == ManualMatchStatus.APPROVED && tx.getManualMatchAction() == ManualMatchAction.MATCH) {
                    tx.setStatus(CONSTANTS.MATCH);
                    // Set matchDate to manualMatchReconDate
                    if (tx.getManualMatchReconDate() != null) {
                        tx.setMatchDate(java.sql.Date.valueOf(tx.getManualMatchReconDate().toLocalDate()));
                    }
                    if (tx.getSession() != null) {
                        tx.setMatchedOnSessionId(tx.getSession().getId());
                    }
                    clearStaleOutstandingTracker(tx);
                    touchedScopes.add(scopeOf(tx));
                } else if (request.getDecision() == ManualMatchStatus.APPROVED && tx.getManualMatchAction() == ManualMatchAction.UNMATCH) {
                    tx.setStatus(CONSTANTS.EXCEPTION);
                    tx.setMatchDate(null);
                    tx.setMatchedOnSessionId(null);
                    touchedScopes.add(scopeOf(tx));
                }
                transactionsRepository.save(tx);
                continue;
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
                // Set matchDate to manualMatchReconDate for both transactions
                if (tx.getManualMatchReconDate() != null) {
                    tx.setMatchDate(java.sql.Date.valueOf(tx.getManualMatchReconDate().toLocalDate()));
                }
                if (counterpart.getManualMatchReconDate() != null) {
                    counterpart.setMatchDate(java.sql.Date.valueOf(counterpart.getManualMatchReconDate().toLocalDate()));
                }
                if (tx.getSession() != null) {
                    tx.setMatchedOnSessionId(tx.getSession().getId());
                }
                if (counterpart.getSession() != null) {
                    counterpart.setMatchedOnSessionId(counterpart.getSession().getId());
                }
                clearStaleOutstandingTracker(tx);
                clearStaleOutstandingTracker(counterpart);
                touchedScopes.add(scopeOf(tx));
                touchedScopes.add(scopeOf(counterpart));
            }else if( request.getDecision() == ManualMatchStatus.APPROVED && tx.getManualMatchAction() == ManualMatchAction.UNMATCH){

                tx.setStatus(CONSTANTS.EXCEPTION);
                tx.setMatchDate(null);
                tx.setMatchedOnSessionId(null);
                counterpart.setStatus(CONSTANTS.EXCEPTION);
                counterpart.setMatchDate(null);
                counterpart.setMatchedOnSessionId(null);
                touchedScopes.add(scopeOf(tx));
                touchedScopes.add(scopeOf(counterpart));

            }

//            if (request.getDecision() == ManualMatchStatus.REJECTED) {
//                tx.setCorrespondingManualMatchTransactionId(null);
//                counterpart.setCorrespondingManualMatchTransactionId(null);
//            }

            transactionsRepository.save(tx);
            transactionsRepository.save(counterpart);
        }

        for (GlAnalyticsScope scope : touchedScopes) {
            reconMgtService.recomputeGlAnalytics(
                    scope.moduleTypeId(), scope.glId(), scope.reconDate(), scope.sessionId());
        }
    }

    private void clearStaleOutstandingTracker(Transactions tx) {
        if (tx == null || tx.getId() == null || tx.getManualMatchReconDate() == null) {
            return;
        }

        java.sql.Date matchReconDate = java.sql.Date.valueOf(tx.getManualMatchReconDate().toLocalDate());

        try {
            List<NewOutstandingTracker> trackers = outstandingTrackerRepository.findByTransaction(tx);
            for (NewOutstandingTracker tracker : trackers) {
                if (matchReconDate.equals(tracker.getFirstSeenDate())) {
                    outstandingTrackerRepository.delete(tracker);
                } else {
                    java.sql.Date dayBeforeMatch = java.sql.Date.valueOf(tx.getManualMatchReconDate().toLocalDate().minusDays(1));
                    tracker.setLastSeenDate(dayBeforeMatch);
                    if (tracker.getCounter() != null) {
                        tracker.setCounter(tracker.getCounter() - 1);
                    }
                    outstandingTrackerRepository.save(tracker);
                }
            }
        } catch (Exception e) {
            log.warn("Could not update outstanding tracker for manually matched transaction {}: {}", tx.getId(), e.getMessage());
        }
    }

    private GlAnalyticsScope scopeOf(Transactions tx) {
        Date analyticsReconDate = tx.getManualMatchReconDate() != null
                ? java.sql.Date.valueOf(tx.getManualMatchReconDate().toLocalDate())
                : tx.getReconDate();
        return new GlAnalyticsScope(
                tx.getModuleTypeId(),
                tx.getGlMaintenance() != null ? tx.getGlMaintenance().getId() : null,
                analyticsReconDate,
                tx.getSession() != null ? tx.getSession().getId() : null
        );
    }

    private record GlAnalyticsScope(Long moduleTypeId, Long glId, Date reconDate, Long sessionId) {}

    private boolean isManualManyToManyEnabled(Transactions tx) {
        if (tx == null) {
            return false;
        }
        if (tx.getModuleType() != null && tx.getModuleType().getHasManyToManyManualMatching() != null) {
            return Boolean.TRUE.equals(tx.getModuleType().getHasManyToManyManualMatching());
        }
        if (tx.getGlMaintenance() != null
                && tx.getGlMaintenance().getModuleType() != null
                && tx.getGlMaintenance().getModuleType().getHasManyToManyManualMatching() != null) {
            return Boolean.TRUE.equals(tx.getGlMaintenance().getModuleType().getHasManyToManyManualMatching());
        }
        return false;
    }

    private boolean isVarianceCheckEnabled(Transactions tx) {
        if (tx == null) {
            return false;
        }
        if (tx.getModuleType() != null && tx.getModuleType().getHasVarianceCheck() != null) {
            return Boolean.TRUE.equals(tx.getModuleType().getHasVarianceCheck());
        }
        if (tx.getGlMaintenance() != null
                && tx.getGlMaintenance().getModuleType() != null
                && tx.getGlMaintenance().getModuleType().getHasVarianceCheck() != null) {
            return Boolean.TRUE.equals(tx.getGlMaintenance().getModuleType().getHasVarianceCheck());
        }
        return false;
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


        List<Transactions> transactions = transactionsRepository.findManualMatchTransactionsByStatus(
                manualMatchStatus, reconDate, glMaintenanceIds
        );

        Map<String, List<Transactions>> grouped = transactions.stream()
                .filter(tx -> tx.getManualMatchBatchId() != null && !tx.getManualMatchBatchId().isBlank())
                .collect(Collectors.groupingBy(
                        Transactions::getManualMatchBatchId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        List<ManualMatchBatchResponseDTO> batches = grouped.entrySet().stream()
                .map(entry -> {
                    List<Transactions> batchTxs = entry.getValue();
                    Transactions head = batchTxs.get(0);
                    return ManualMatchBatchResponseDTO.builder()
                            .id(head.getId())
                            .batchId(entry.getKey())
                            .action(head.getManualMatchAction() != null ? head.getManualMatchAction().name() : null)
                            .moduleName(resolveManualMatchBatchModuleName(batchTxs))
                            .reconDate(head.getReconDate() != null ? new SimpleDateFormat("yyyy-MM-dd").format(head.getReconDate()) : null)
                            .requestedAt(head.getManualMatchRequestedAt() != null ? head.getManualMatchRequestedAt().toString() : null)
                            .reviewedAt(head.getManualMatchReviewedAt() != null ? head.getManualMatchReviewedAt().toString() : null)
                            .requestedBy(head.getManualMatchRequestedBy())
                            .reviewedBy(head.getManualMatchReviewedBy())
                            .reason(head.getManualMatchReason())
                            .status(head.getManualMatchStatus() != null ? head.getManualMatchStatus().name() : null)
                            .transactionCount(batchTxs.size())
                            .build();
                })
                .toList();

        int fromIndex = (int) pageable.getOffset();
        int toIndex = Math.min(fromIndex + pageable.getPageSize(), batches.size());
        List<ManualMatchBatchResponseDTO> content = fromIndex >= batches.size() ? List.of() : batches.subList(fromIndex, toIndex);
        Page<ManualMatchBatchResponseDTO> page = new PageImpl<>(content, pageable, batches.size());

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


    private String resolveManualMatchBatchModuleName(List<Transactions> batchTxs) {
        if (batchTxs == null || batchTxs.isEmpty()) {
            return null;
        }

        String moduleNames = batchTxs.stream()
                .map(tx -> {
                    if (tx.getModuleType() != null) {
                        return tx.getModuleType().getModuleName();
                    }
                    if (tx.getGlMaintenance() != null && tx.getGlMaintenance().getModuleType() != null) {
                        return tx.getGlMaintenance().getModuleType().getModuleName();
                    }
                    return null;
                })
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(name -> !name.isBlank())
                .distinct()
                .collect(Collectors.joining(", "));

        return moduleNames.isBlank() ? null : moduleNames;
    }

    public EntityResponse<?> getTransactionsByBatchId(String batchId) {
        List<Transactions> batchTransactions = transactionsRepository.findByManualMatchBatchIdOrderByTranAmountAsc(batchId);

        List<TransactionDTO> records = batchTransactions.stream()
                .map(dynamicAnalyticsService::convertToDTO)
                .toList();

        EntityResponse<Object> response = new EntityResponse<>();
        response.setStatusCode(HttpStatus.OK.value());
        response.setMessage(records.isEmpty() ? "No transactions found for batch." : "Batch transactions fetched successfully.");
        response.setEntity(records);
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
