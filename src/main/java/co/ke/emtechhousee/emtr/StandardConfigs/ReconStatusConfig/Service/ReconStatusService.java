package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconLockRegistry;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Repository.ColumnRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReconStatusDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReviewAction;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReviewRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.StatusConditionDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ActivationStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.StatusCondition;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static java.util.Map.entry;

@Service
@Slf4j
@RequiredArgsConstructor
public class ReconStatusService {
    @Data
    @AllArgsConstructor
    private static class CandidateSet {
        Set<Integer> sourceIndices;
        Set<Integer> destIndices;
        List<Transactions> sourceRecords;
        List<Transactions> destRecords;
        Boolean sourceRecordsProcessed;
        Boolean destRecordsProcessed;
        Map<Integer, Set<Integer>> matchPairs;
    }

    private final ReconStatusRepo reconStatusRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final AuditTrailProvider audit;
    private final ReconHelperMethods reconHelperMethods;
    private final ColumnRepository columnRepository;
    private final ReconLockRegistry lockRegistry;
    private volatile List<String> cachedColumnNames;
    private static final Map<String, Function<Transactions, Object>> FIELD_EXTRACTORS =
            Map.<String, Function<Transactions, Object>>ofEntries(
                    entry("rrn", Transactions::getRrn),
                    entry("solId", Transactions::getSolId),
                    entry("tranAmount", Transactions::getTranAmount),
                    entry("feeAmount", Transactions::getFeeAmount),
                    entry("tranType", Transactions::getTranType),
                    entry("tranId", Transactions::getTranId),
                    entry("tranDate", Transactions::getTranDate),
                    entry("valueDate", Transactions::getValueDate),
                    entry("reconDate", Transactions::getReconDate),
                    entry("matchDate", Transactions::getMatchDate),
                    entry("tranRemarks", Transactions::getTranRemarks),
                    entry("exceptionReason", Transactions::getExceptionReason),
                    entry("tranParticular", Transactions::getTranParticular),
                    entry("source", Transactions::getSource),
                    entry("statementAccount", Transactions::getStatementAccount),
                    entry("glAccount", Transactions::getGlAccount),
                    entry("customerAccount", Transactions::getCustomerAccount),
                    entry("phoneNumber", Transactions::getPhoneNumber),
                    entry("cardNumber", Transactions::getCardNumber),
                    entry("status", Transactions::getStatus),
                    entry("description", Transactions::getDescription),

                    entry("branch", Transactions::getBranch),
                    entry("commissionAmount", Transactions::getCommissionAmount),
                    entry("fxAmount", Transactions::getFxAmount),
                    entry("agentCode", Transactions::getAgentCode),
                    entry("refNum", Transactions::getRefNum),
                    entry("tranParticular2", Transactions::getTranParticular2),
                    entry("totalAmount", Transactions::getTotalAmount),
                    entry("refCurrency", Transactions::getRefCurrency),
                    entry("accountCurrency", Transactions::getAccountCurrency),
                    entry("transactionCurrency", Transactions::getTransactionCurrency),
                    entry("rate", Transactions::getRate),
                    entry("channel", Transactions::getChannel),
                    entry("invoiceId", Transactions::getInvoiceId),
                    entry("consumerId", Transactions::getConsumerId),
                    entry("tranEventCode", Transactions::getTranEventCode),
                    entry("paymentTrackingId", Transactions::getPaymentTrackingId),
                    entry("tranStatus", Transactions::getTranStatus),
                    entry("columnA", Transactions::getColumnA),
                    entry("columnB", Transactions::getColumnB),
                    entry("columnC", Transactions::getColumnC),
                    entry("columnD", Transactions::getColumnD),
                    entry("columnE", Transactions::getColumnE),
                    entry("columnF", Transactions::getColumnF),
                    entry("columnG", Transactions::getColumnG),
                    entry("columnH", Transactions::getColumnH),
                    entry("columnI", Transactions::getColumnI),
                    entry("columnJ", Transactions::getColumnJ),
                    entry("columnK", Transactions::getColumnK),
                    entry("columnL", Transactions::getColumnL),
                    entry("columnM", Transactions::getColumnM),
                    entry("columnN", Transactions::getColumnN),
                    entry("columnO", Transactions::getColumnO),
                    entry("columnP", Transactions::getColumnP),
                    entry("columnQ", Transactions::getColumnQ),
                    entry("columnR", Transactions::getColumnR),
                    entry("columnS", Transactions::getColumnS),
                    entry("columnT", Transactions::getColumnT),
                    entry("columnU", Transactions::getColumnU),
                    entry("columnV", Transactions::getColumnV),
                    entry("columnW", Transactions::getColumnW),
                    entry("columnX", Transactions::getColumnX),
                    entry("columnY", Transactions::getColumnY),
                    entry("columnZ", Transactions::getColumnZ)
            );


    @Transactional
    public EntityResponse<?> addNewReconStatus(ReconStatusDTO reconStatusDTO) {
        EntityResponse<?> response = new EntityResponse<>();

        ModuleType moduleType = moduleTypeRepo
                .findById(reconStatusDTO.getModuleTypeId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Module type not found!", "MODULE_TYPE_NOT_FOUND"));

        log.info("Adding new recon status '{}' for {} module", reconStatusDTO.getStatusName(), moduleType.getModuleName());

        ReconStatus reconStatus = new ReconStatus();
        reconStatus.setStatusName(reconStatusDTO.getStatusName());
        reconStatus.setReason(reconStatusDTO.getReason());
        reconStatus.setPriority(reconStatusDTO.getPriority());
        reconStatus.setIsCarriedForward(reconStatusDTO.getIsCarriedForward());
        reconStatus.setHasManualMatching(reconStatusDTO.getHasManualMatching());
        reconStatus.setIsUsedToProcessOtherStatuses(reconStatusDTO.getIsUsedToProcessOtherStatuses());

        for (StatusConditionDTO conditionDTO : reconStatusDTO.getConditions()) {
            StatusCondition newCondition = new StatusCondition();
            updateStatusConditionFields(conditionDTO, newCondition);
            reconStatus.addCondition(newCondition);
        }

        moduleType.addReconStatus(reconStatus);

        ReconStatus savedReconStatus = reconStatusRepo.save(reconStatus);

        log.info("Recon status created successfully with ID: {} and {} conditions",
                savedReconStatus.getId(), savedReconStatus.getConditions().size());

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.CREATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Added recon status '%s' with %d conditions for %s module",
                        savedReconStatus.getStatusName(),
                        savedReconStatus.getConditions().size(),
                        moduleType.getModuleName()));

        response.setMessage("Recon Status Created Successfully");
        response.setStatusCode(HttpStatus.CREATED.value());

        return response;
    }

    public EntityResponse<?> reviewReconStatus(ReviewRequestDTO reviewRequestDTO) {
        EntityResponse<?> response = new EntityResponse<>();

        ReconStatus reconStatus = reconStatusRepo
                .findById(reviewRequestDTO.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon Status not found!", "RECON_STATUS_NOT_FOUND"));

        String user = getUser();

        // Maker-checker
        if ((Objects.equals(reconStatus.getStatus(), ActivationStatus.PENDING_ACTIVATION) && user.equals(reconStatus.getCreatedBy()))
                || user.equals(reconStatus.getRequestedBy())
        ) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "You cannot review a request you initiated!",
                    "SELF_REVIEW_NOT_ALLOWED");
        }

        Long id = reviewRequestDTO.getId();
        ReviewAction action = reviewRequestDTO.getAction();
        String reviewReason = reviewRequestDTO.getReason();

        log.info("Reviewing recon status with id {}... action: {}", id, action);

        //Review
        switch (action) {
            case Approve -> {
                switch (reconStatus.getStatus()) {
                    case PENDING_ACTIVATION -> activateReconStatus(reconStatus, user, reviewReason);
                    case PENDING_DEACTIVATION -> deactivateReconStatus(reconStatus, user, reviewReason);
                    case PENDING_RESTORATION -> restoreReconStatus(reconStatus, user, reviewReason);
                    case PENDING_DELETION -> deleteReconStatus(id);
                }
            }
            case Reject -> {
                switch (reconStatus.getStatus()) {
                    case PENDING_ACTIVATION -> rejectReconStatus(reconStatus, user, reviewReason);
                    case PENDING_RESTORATION -> deactivateReconStatus(reconStatus, user, reviewReason);
                    case PENDING_DEACTIVATION, PENDING_DELETION -> {
                        switch (reconStatus.getPrevStatus()) {
                            case ACTIVE -> restoreReconStatus(reconStatus, user, reviewReason);
                            case INACTIVE -> deactivateReconStatus(reconStatus, user, reviewReason);
                            case REJECTED -> rejectReconStatus(reconStatus, user, reviewReason);
                        }
                    }
                }
            }
        }

        response.setMessage("Recon status reviewed successfully");
        response.setStatusCode(HttpStatus.OK.value());

        return response;
    }

    private void activateReconStatus(ReconStatus reconStatus, String user, String reviewReason) {
        log.info("Activating recon status with id {}", reconStatus.getId());

        reconStatus.markActivated(user);
        reconStatus.setReviewReason(reviewReason);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} activated successfully", reconStatus.getId());

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.ACTIVATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Activated recon status with ID %d", reconStatus.getId()));
    }

    private void deactivateReconStatus(ReconStatus reconStatus, String user, String reviewReason) {
        log.info("Deactivating recon status with id {}", reconStatus.getId());

        reconStatus.markDeactivated(user);
        reconStatus.setReviewReason(reviewReason);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} deactivated successfully", reconStatus.getId());

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.DEACTIVATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Deactivated recon status with ID %d", reconStatus.getId()));
    }

    private void restoreReconStatus(ReconStatus reconStatus, String user, String reviewReason) {
        log.info("Restoring recon status with id {}", reconStatus.getId());

        reconStatus.markRestored(user);
        reconStatus.setReviewReason(reviewReason);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} restored successfully", reconStatus.getId());

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.ACTIVATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Restored recon status with ID %d", reconStatus.getId()));
    }

    private void deleteReconStatus(Long id) {
        log.info("Permanently deleting recon status with id {}", id);

        reconStatusRepo.deleteById(id);

        log.info("Recon status with ID {} permanently deleted successfully", id);

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.DELETE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Permanently deleted recon status with ID %d", id));
    }

    private void rejectReconStatus(ReconStatus reconStatus, String user, String reviewReason) {
        log.info("Rejecting recon status with id {}", reconStatus.getId());

        reconStatus.markRejected(user);
        reconStatus.setReviewReason(reviewReason);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} rejected successfully", reconStatus.getId());

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.REJECT,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Rejected recon status with ID %d", reconStatus.getId()));
    }

    private String getUser() {
        String user;
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            user = "SYSTEM";
        } else {
            user = authentication.getName();
        }
        return user;
    }

    public EntityResponse<Map<String, Object>> getAllReconStatuses(Pageable pageable, String status) {
        EntityResponse<Map<String, Object>> entityResponse = new EntityResponse<>();
        Map<String, Object> response = new HashMap<>();

        Page<ReconStatus> page;

        if (Objects.isNull(status)) page = reconStatusRepo.findAllReconStatuses(pageable);
        else page = reconStatusRepo.findAllReconStatuses(pageable, status);

        return buildResponse(entityResponse, response, page);
    }

    public EntityResponse<ReconStatus> getById(Long id) {
        EntityResponse<ReconStatus> response = new EntityResponse<>();

        ReconStatus reconStatus = reconStatusRepo
                .findByIdWithDetails(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon status not found!", "RECON_STATUS_NOT_FOUND"));

        response.setMessage("Recon status fetched successfully");
        response.setStatusCode(HttpStatus.OK.value());
        response.setEntity(reconStatus);

        return response;
    }

    public EntityResponse<Map<String, Object>> getByModuleType(Pageable pageable, Long moduleTypeId, String status) {
        EntityResponse<Map<String, Object>> entityResponse = new EntityResponse<>();
        Map<String, Object> response = new HashMap<>();

        Page<ReconStatus> page;

        if (Objects.isNull(status)) page = reconStatusRepo.findByModuleType(pageable, moduleTypeId);
        else page = reconStatusRepo.findByModuleType(pageable, moduleTypeId, status);

        return buildResponse(entityResponse, response, page);
    }

    public EntityResponse<?> updateReconStatus(ReconStatusDTO reconStatusDTO) {
        EntityResponse<?> response = new EntityResponse<>();

        ReconStatus reconStatus = reconStatusRepo
                .findById(reconStatusDTO.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon Status not found!", "RECON_STATUS_NOT_FOUND"));

        log.info("Updating recon status with id {}", reconStatusDTO.getId());

        if (!Objects.equals(reconStatusDTO.getModuleTypeId(), reconStatus.getModuleType().getId())) {
            ModuleType newModuleType = moduleTypeRepo
                    .findById(reconStatusDTO.getModuleTypeId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Module type not found!", "MODULE_TYPE_NOT_FOUND"));

            ModuleType previousModuleType = reconStatus.getModuleType();
            previousModuleType.removeReconStatus(reconStatus);

            newModuleType.addReconStatus(reconStatus);
        }

        reconStatus.setStatusName(reconStatusDTO.getStatusName());
        reconStatus.setReason(reconStatusDTO.getReason());
        reconStatus.setPriority(reconStatusDTO.getPriority());
        reconStatus.setIsCarriedForward(reconStatusDTO.getIsCarriedForward());
        reconStatus.setHasManualMatching(reconStatusDTO.getHasManualMatching());
        reconStatus.setIsUsedToProcessOtherStatuses(reconStatusDTO.getIsUsedToProcessOtherStatuses());

        updateStatusConditions(reconStatusDTO, reconStatus);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} updated successfully", reconStatusDTO.getId());

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.UPDATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Updated recon status with ID %d", reconStatusDTO.getId()));

        response.setMessage("Recon status updated successfully");
        response.setStatusCode(HttpStatus.OK.value());

        return response;
    }

    private void updateStatusConditions(ReconStatusDTO dto, ReconStatus entity) {
        Map<Long, StatusCondition> existingById = entity.getConditions()
                .stream()
                .filter(c -> c.getId() != null)
                .collect(Collectors.toMap(StatusCondition::getId, c -> c));

        List<StatusCondition> updatedList = new ArrayList<>();

        for (StatusConditionDTO cDto : dto.getConditions()) {
            StatusCondition condition;

            if (cDto.getId() != null && existingById.containsKey(cDto.getId())) {
                condition = existingById.get(cDto.getId());
                existingById.remove(cDto.getId());
            } else {
                condition = new StatusCondition();
                condition.setReconStatus(entity);
            }

            updateStatusConditionFields(cDto, condition);

            updatedList.add(condition);
        }

        for (StatusCondition leftover : existingById.values()) {
            entity.removeCondition(leftover);
        }

        entity.getConditions().clear();
        entity.getConditions().addAll(updatedList);
    }

    private void updateStatusConditionFields(StatusConditionDTO conditionDTO, StatusCondition condition) {
        condition.setSequenceOrder(conditionDTO.getSequenceOrder());
        condition.setOperationType(conditionDTO.getOperationType());
        condition.setConditionCategory(conditionDTO.getConditionCategory());
        condition.setFieldA(conditionDTO.getFieldA());
        condition.setOperator(conditionDTO.getOperator());
        condition.setFieldB(conditionDTO.getFieldB());
        condition.setLiteralValue(conditionDTO.getLiteralValue());
    }

    public EntityResponse<Map<String, Object>> search(Pageable pageable, String searchValue, String status) {
        EntityResponse<Map<String, Object>> entityResponse = new EntityResponse<>();
        Map<String, Object> response = new HashMap<>();

        Page<ReconStatus> page = reconStatusRepo.search(pageable, searchValue, status);
        return buildResponse(entityResponse, response, page);
    }

    public EntityResponse<?> markReconStatusForDeactivation(Long id) {
        EntityResponse<?> response = new EntityResponse<>();

        ReconStatus reconStatus = reconStatusRepo
                .findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon Status not found!", "RECON_STATUS_NOT_FOUND"));

        log.info("Marking recon status with id {} for deactivation", id);

        String user = getUser();

        reconStatus.markPendingDeactivation(user);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} marked for deactivation successfully", id);

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.UPDATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Marked recon status with ID %d for deactivation", id));

        response.setMessage("Recon status marked for deactivation successfully");
        response.setStatusCode(HttpStatus.OK.value());

        return response;
    }

    public EntityResponse<?> markReconStatusForRestoration(Long id) {
        EntityResponse<?> response = new EntityResponse<>();

        ReconStatus reconStatus = reconStatusRepo
                .findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon Status not found!", "RECON_STATUS_NOT_FOUND"));

        log.info("Marking recon status with id {} for restoration", id);

        String user = getUser();

        reconStatus.markPendingRestoration(user);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} marked for restoration successfully", id);

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.UPDATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Marked recon status with ID %d for restoration", id));

        response.setMessage("Recon status marked for restoration successfully");
        response.setStatusCode(HttpStatus.OK.value());

        return response;
    }

    public EntityResponse<?> markReconStatusForDeletion(Long id) {
        EntityResponse<?> response = new EntityResponse<>();

        ReconStatus reconStatus = reconStatusRepo
                .findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon Status not found!", "RECON_STATUS_NOT_FOUND"));

        log.info("Marking recon status with id {} for deletion", id);

        String user = getUser();

        reconStatus.markPendingDeletion(user);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} marked for deletion successfully", id);

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.UPDATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Marked recon status with ID %d for deletion", id));

        response.setMessage("Recon status marked for deletion successfully");
        response.setStatusCode(HttpStatus.OK.value());

        return response;
    }


    @NotNull
    private EntityResponse<Map<String, Object>> buildResponse(EntityResponse<Map<String, Object>> entityResponse, Map<String, Object> response, Page<ReconStatus> page) {
        List<ReconStatus> requests = page.getContent();

        response.put("data", requests);
        response.put("currentPage", page.getNumber());
        response.put("totalItems", page.getTotalElements());
        response.put("totalPages", page.getTotalPages());

        entityResponse.setMessage("Recon Statuses Fetched Successfully");
        entityResponse.setStatusCode(HttpStatus.OK.value());
        entityResponse.setEntity(response);

        return entityResponse;
    }


    public void classifyRecords(List<Transactions> sourceRecords, List<Transactions> destinationRecords, Long moduleTypeId, Date reconDate, Long sessionId) {
        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId);
        List<ReconStatus> reconStatuses = reconStatusRepo.findActiveReconStatuses(moduleTypeId);

        Set<Integer> globalProcessedSourceIndices = new HashSet<>();
        Set<Integer> globalProcessedDestIndices = new HashSet<>();
        Set<Integer> globalProcessedSourceIndicesToBeReUsed = new HashSet<>();
        Set<Integer> globalProcessedDestIndicesToBeReUsed = new HashSet<>();

        log.info("\n");
        log.info("------------------ PROCESSING RECON STATUSES ------------------");

        for (ReconStatus reconStatus : reconStatuses) {
            lockRegistry.updateActivity(lockKey);
            log.info("Processing ReconStatus: {}", reconStatus.getStatusName());

            if (reconStatus.getConditions() == null || reconStatus.getConditions().isEmpty()) {
                log.warn("ReconStatus {} has no conditions, skipping", reconStatus.getId());
                continue;
            }

            CandidateSet candidates = new CandidateSet(
                    new HashSet<>(),
                    new HashSet<>(),
                    sourceRecords,
                    destinationRecords,
                    false,
                    false,
                    new HashMap<>()
            );

            for (int i = 0; i < sourceRecords.size(); i++) {
                if (!globalProcessedSourceIndices.contains(i)) {
                    candidates.getSourceIndices().add(i);
                }
            }
            for (int i = 0; i < destinationRecords.size(); i++) {
                if (!globalProcessedDestIndices.contains(i)) {
                    candidates.getDestIndices().add(i);
                }
            }

            for (StatusCondition condition : reconStatus.getConditions()) {
                if (candidates.getSourceIndices().isEmpty() && candidates.getDestIndices().isEmpty()) {
                    break;
                }

                candidates = processCondition(candidates, condition);
            }

            int recordsMatched = 0;

            if (candidates.getSourceRecordsProcessed()) {
                for (Integer i : candidates.getSourceIndices()) {
                    recordsMatched = markIndexAsProcessed(
                            sourceRecords, globalProcessedSourceIndices, globalProcessedSourceIndicesToBeReUsed,
                            reconStatus, recordsMatched, i, reconDate, sessionId
                    );
                }
            }

            if (candidates.getDestRecordsProcessed()) {
                for (Integer i : candidates.getDestIndices()) {
                    recordsMatched = markIndexAsProcessed(
                            destinationRecords, globalProcessedDestIndices, globalProcessedDestIndicesToBeReUsed,
                            reconStatus, recordsMatched, i, reconDate, sessionId
                    );
                }
            }

            log.info("----- Done Processing ReconStatus: {}. Records Matched: {} -----", reconStatus.getStatusName(), recordsMatched);
        }

        log.info("----- Creating Outstanding Trackers -----");

        for (Transactions sourceRecord : sourceRecords) {
            lockRegistry.updateActivity(lockKey);
            createOutstandingTracker(reconDate, sessionId, sourceRecord);
        }

        for (Transactions destinationRecord : destinationRecords) {
            lockRegistry.updateActivity(lockKey);
            createOutstandingTracker(reconDate, sessionId, destinationRecord);
        }

        log.info("----- Done Creating Outstanding Trackers -----");

        log.info("------------------ DONE PROCESSING RECON STATUSES ------------------");
    }

    private void createOutstandingTracker(Date reconDate, Long sessionId, Transactions transaction) {
        if (!Objects.equals(transaction.getStatus(), CONSTANTS.MATCH)) {
//            reconHelperMethods.keepOutstandingStatuses(transaction, transaction.getStatus(), reconDate, sessionId);
            reconHelperMethods.keepOutstandingStatusesOnce(transaction, transaction.getStatus(), reconDate, sessionId);
        }
    }

    private int markIndexAsProcessed(
            List<Transactions> records,
            Set<Integer> globalProcessedIndices,
            Set<Integer> globalProcessedIndicesToBeReUsed,
            ReconStatus reconStatus,
            int recordsMatched,
            Integer index,
            Date reconDate,
            Long sessionId
    ) {
        if (!globalProcessedIndicesToBeReUsed.contains(index)) {
            records.get(index).setStatus(reconStatus.getStatusName());
            records.get(index).setDescription(reconStatus.getReason());
            recordsMatched++;

            if (Objects.equals(reconStatus.getStatusName(), CONSTANTS.MATCH)) {
                records.get(index).setMatchDate(reconDate);
                records.get(index).setMatchedOnSessionId(sessionId);
            }

            if (reconStatus.getIsUsedToProcessOtherStatuses()) {
                globalProcessedIndicesToBeReUsed.add(index);
            } else {
                globalProcessedIndices.add(index);
            }
        }
        return recordsMatched;
    }

    private CandidateSet processCondition(CandidateSet candidates, StatusCondition condition) {
        Set<Integer> newSourceIndices = new HashSet<>();
        Set<Integer> newDestIndices = new HashSet<>();
        Map<Integer, Set<Integer>> newMatchPairs = new HashMap<>();
        Boolean sourceRecordsProcessed = candidates.getSourceRecordsProcessed();
        Boolean destRecordsProcessed = candidates.getDestRecordsProcessed();

        switch (condition.getConditionCategory()) {
            case SOURCE -> {
                newSourceIndices = filterByCondition(
                        candidates.getSourceRecords(),
                        candidates.getSourceIndices(),
                        condition
                );
                newDestIndices = candidates.getDestIndices();
                newMatchPairs = candidates.getMatchPairs();

                if (!sourceRecordsProcessed) sourceRecordsProcessed = true;
            }
            case DESTINATION -> {
                newDestIndices = filterByCondition(
                        candidates.getDestRecords(),
                        candidates.getDestIndices(),
                        condition
                );
                newSourceIndices = candidates.getSourceIndices();
                newMatchPairs = candidates.getMatchPairs();

                if (!destRecordsProcessed) destRecordsProcessed = true;
            }
            case SOURCE_VS_SOURCE -> {
                var result = filterByComparisonWithPairs(
                        candidates.getSourceRecords(),
                        candidates.getSourceRecords(),
                        candidates.getSourceIndices(),
                        candidates.getSourceIndices(),
                        candidates.getMatchPairs(),
                        condition
                );
                newSourceIndices = result.getKey();
                newMatchPairs = result.getValue();
                newDestIndices = candidates.getDestIndices();

                if (!sourceRecordsProcessed) sourceRecordsProcessed = true;
            }
            case DESTINATION_VS_DESTINATION -> {
                var result = filterByComparisonWithPairs(
                        candidates.getDestRecords(),
                        candidates.getDestRecords(),
                        candidates.getDestIndices(),
                        candidates.getDestIndices(),
                        candidates.getMatchPairs(),
                        condition
                );
                newDestIndices = result.getKey();
                newMatchPairs = result.getValue();
                newSourceIndices = candidates.getSourceIndices();

                if (!destRecordsProcessed) destRecordsProcessed = true;
            }
            case SOURCE_VS_DESTINATION -> {
                var result = filterSourceVsDestComparisonWithPairs(
                        candidates.getSourceRecords(),
                        candidates.getDestRecords(),
                        candidates.getSourceIndices(),
                        candidates.getDestIndices(),
                        candidates.getMatchPairs(),
                        condition
                );
                newSourceIndices = result.getSourceIndices();
                newDestIndices = result.getDestIndices();
                newMatchPairs = result.getMatchPairs();

                if (!sourceRecordsProcessed) sourceRecordsProcessed = true;
                if (!destRecordsProcessed) destRecordsProcessed = true;
            }
        }

        return new CandidateSet(newSourceIndices, newDestIndices,
                candidates.getSourceRecords(), candidates.getDestRecords(),
                sourceRecordsProcessed, destRecordsProcessed, newMatchPairs);
    }

    private Set<Integer> filterByCondition(
            List<Transactions> records,
            Set<Integer> candidateIndices,
            StatusCondition condition
    ) {
        Set<Integer> matching = new HashSet<>();
        List<String> columnNames = getColumnNames();
        Map<String, Object> transactionDetails = new HashMap<>();

        for (Integer i : candidateIndices) {
            populateTransactionDetailsMap(records.get(i), transactionDetails, columnNames);

            if (evaluateSingleCondition(transactionDetails, condition)) {
                matching.add(i);
            }

            transactionDetails.clear();
        }

        return matching;
    }

    private Map.Entry<Set<Integer>, Map<Integer, Set<Integer>>> filterByComparisonWithPairs(
            List<Transactions> recordsA,
            List<Transactions> recordsB,
            Set<Integer> candidateIndicesA,
            Set<Integer> candidateIndicesB,
            Map<Integer, Set<Integer>> existingPairs,
            StatusCondition condition
    ) {
        Set<Integer> matchingIndices = new HashSet<>();
        Map<Integer, Set<Integer>> newMatchPairs = new HashMap<>();

        if (existingPairs.isEmpty()) {
            //First Status Condition
            if (isEqualityCheck(condition)) {
                return filterByMapBasedEqualityWithPairs(recordsA, recordsB, candidateIndicesA, candidateIndicesB, condition);
            } else {
                return filterByPairwiseComparisonWithPairs(recordsA, recordsB, candidateIndicesA, candidateIndicesB, condition);
            }
        }

        filterForExistingPairs(recordsA, recordsB, candidateIndicesA, candidateIndicesB, existingPairs, condition, matchingIndices, matchingIndices, newMatchPairs);

        return Map.entry(matchingIndices, newMatchPairs);
    }

    private CandidateSet filterSourceVsDestComparisonWithPairs(
            List<Transactions> sourceRecords,
            List<Transactions> destRecords,
            Set<Integer> candidateSourceIndices,
            Set<Integer> candidateDestIndices,
            Map<Integer, Set<Integer>> existingPairs,
            StatusCondition condition
    ) {
        Set<Integer> matchingSourceIndices;
        Set<Integer> matchingDestIndices;
        Map<Integer, Set<Integer>> newMatchPairs;

        if (existingPairs.isEmpty()) {
            //First Condition
            if (isEqualityCheck(condition)) {
                var result = filterSourceVsDestMapBasedWithPairs(sourceRecords, destRecords,
                        candidateSourceIndices, candidateDestIndices, condition);
                matchingSourceIndices = result.getSourceIndices();
                matchingDestIndices = result.getDestIndices();
                newMatchPairs = result.getMatchPairs();
            } else {
                var result = filterSourceVsDestPairwiseWithPairs(sourceRecords, destRecords,
                        candidateSourceIndices, candidateDestIndices, condition);
                matchingSourceIndices = result.getSourceIndices();
                matchingDestIndices = result.getDestIndices();
                newMatchPairs = result.getMatchPairs();
            }

        } else {
            matchingSourceIndices = new HashSet<>();
            matchingDestIndices = new HashSet<>();
            newMatchPairs = new HashMap<>();

            filterForExistingPairs(sourceRecords, destRecords, candidateSourceIndices, candidateDestIndices, existingPairs, condition, matchingSourceIndices, matchingDestIndices, newMatchPairs);
        }

        return new CandidateSet(matchingSourceIndices, matchingDestIndices,
                sourceRecords, destRecords, true, true, newMatchPairs);
    }

    private void filterForExistingPairs(List<Transactions> sourceRecords, List<Transactions> destRecords, Set<Integer> candidateSourceIndices, Set<Integer> candidateDestIndices, Map<Integer, Set<Integer>> existingPairs, StatusCondition condition, Set<Integer> matchingSourceIndices, Set<Integer> matchingDestIndices, Map<Integer, Set<Integer>> newMatchPairs) {
        for (Map.Entry<Integer, Set<Integer>> entry : existingPairs.entrySet()) {
            Integer sourceIndex = entry.getKey();
            Set<Integer> matchedDestIndices = entry.getValue();

            if (!candidateSourceIndices.contains(sourceIndex)) continue;

            Set<Integer> stillMatchingDest = new HashSet<>();

            for (Integer destIndex : matchedDestIndices) {
                if (!candidateDestIndices.contains(destIndex)) continue;

                Transactions sourceTx = sourceRecords.get(sourceIndex);
                Transactions destTx = destRecords.get(destIndex);

                Object valueA = FIELD_EXTRACTORS.getOrDefault(condition.getFieldA(), tx -> null).apply(sourceTx);
                Object valueB = FIELD_EXTRACTORS.getOrDefault(condition.getFieldB(), tx -> null).apply(destTx);

                if (valueA != null && valueB != null) {
                    boolean matches;
                    if (isEqualityCheck(condition)) {
                        matches = Objects.equals(valueA.toString().trim(), valueB.toString().trim());
                    } else {
                        matches = evaluatePairwiseCondition(valueA, valueB, condition);
                    }

                    if (matches) {
                        stillMatchingDest.add(destIndex);
                    }
                }
            }

            if (!stillMatchingDest.isEmpty()) {
                matchingSourceIndices.add(sourceIndex);
                matchingDestIndices.addAll(stillMatchingDest);
                newMatchPairs.put(sourceIndex, stillMatchingDest);
            }
        }
    }

    private boolean isEqualityCheck(StatusCondition condition) {
        return switch (condition.getOperationType()) {
            case TEXT_EQUALS -> true;
            case NUMERIC_COMPARISON, DATE_COMPARISON -> "==".equals(condition.getOperator());
            default -> false;
        };
    }

    private Map.Entry<Set<Integer>, Map<Integer, Set<Integer>>> filterByMapBasedEqualityWithPairs(
            List<Transactions> recordsA,
            List<Transactions> recordsB,
            Set<Integer> candidateIndicesA,
            Set<Integer> candidateIndicesB,
            StatusCondition condition
    ) {
        Map<Object, Map<Integer, Transactions>> mapA = new HashMap<>();
        Map<Object, Map<Integer, Transactions>> mapB = new HashMap<>();

        for (Integer i : candidateIndicesA) {
            populateMap(recordsA.get(i), mapA, condition.getFieldA(), i);
        }

        for (Integer i : candidateIndicesB) {
            populateMap(recordsB.get(i), mapB, condition.getFieldB(), i);
        }

        Set<Integer> matchingIndices = new HashSet<>();
        Map<Integer, Set<Integer>> matchPairs = new HashMap<>();

        for (Map.Entry<Object, Map<Integer, Transactions>> entry : mapA.entrySet()) {
            Object key = entry.getKey();
            Map<Integer, Transactions> valueA = entry.getValue();

            if (mapB.containsKey(key)) {
                Map<Integer, Transactions> valueB = mapB.get(key);

                if (valueA.size() > 1 || valueB.size() > 1 ||
                        !Objects.equals(valueA.values().iterator().next(), valueB.values().iterator().next())) {

                    Set<Integer> indicesA = valueA.keySet();
                    Set<Integer> indicesB = valueB.keySet();

                    matchingIndices.addAll(indicesA);
                    matchingIndices.addAll(indicesB);

                    for (Integer indexA : indicesA) {
                        matchPairs.put(indexA, new HashSet<>(
                                indicesB.stream()
                                        .filter(idx -> !Objects.equals(idx, indexA))
                                        .collect(Collectors.toSet()))
                        );
                    }
                }
            }
        }

        return Map.entry(matchingIndices, matchPairs);
    }

    private Map.Entry<Set<Integer>, Map<Integer, Set<Integer>>> filterByPairwiseComparisonWithPairs(
            List<Transactions> recordsA,
            List<Transactions> recordsB,
            Set<Integer> candidateIndicesA,
            Set<Integer> candidateIndicesB,
            StatusCondition condition
    ) {
        Set<Integer> matchingIndices = new HashSet<>();
        Map<Integer, Set<Integer>> matchPairs = new HashMap<>();

        performPairwiseCheck(recordsA, recordsB, candidateIndicesA, candidateIndicesB, condition, matchingIndices, matchingIndices, matchPairs);

        return Map.entry(matchingIndices, matchPairs);
    }

    private CandidateSet filterSourceVsDestMapBasedWithPairs(
            List<Transactions> sourceRecords,
            List<Transactions> destRecords,
            Set<Integer> candidateSourceIndices,
            Set<Integer> candidateDestIndices,
            StatusCondition condition
    ) {
        Map<Object, Map<Integer, Transactions>> mapSource = new HashMap<>();
        Map<Object, Map<Integer, Transactions>> mapDest = new HashMap<>();

        for (Integer i : candidateSourceIndices) {
            populateMap(sourceRecords.get(i), mapSource, condition.getFieldA(), i);
        }

        for (Integer i : candidateDestIndices) {
            populateMap(destRecords.get(i), mapDest, condition.getFieldB(), i);
        }

        Set<Integer> matchingSourceIndices = new HashSet<>();
        Set<Integer> matchingDestIndices = new HashSet<>();
        Map<Integer, Set<Integer>> matchPairs = new HashMap<>();

        for (Map.Entry<Object, Map<Integer, Transactions>> entry : mapSource.entrySet()) {
            Object key = entry.getKey();
            Map<Integer, Transactions> valueSource = entry.getValue();

            if (mapDest.containsKey(key)) {
                Map<Integer, Transactions> valueDest = mapDest.get(key);

                if (valueSource.size() > 1 || valueDest.size() > 1 ||
                        !Objects.equals(valueSource.values().iterator().next(), valueDest.values().iterator().next())) {

                    Set<Integer> sourceIndices = valueSource.keySet();
                    Set<Integer> destIndices = valueDest.keySet();

                    matchingSourceIndices.addAll(sourceIndices);
                    matchingDestIndices.addAll(destIndices);

                    for (Integer sourceIdx : sourceIndices) {
                        matchPairs.put(sourceIdx, new HashSet<>(destIndices));
                    }
                }
            }
        }

        return new CandidateSet(matchingSourceIndices, matchingDestIndices,
                sourceRecords, destRecords, true, true, matchPairs);
    }

    private CandidateSet filterSourceVsDestPairwiseWithPairs(
            List<Transactions> sourceRecords,
            List<Transactions> destRecords,
            Set<Integer> candidateSourceIndices,
            Set<Integer> candidateDestIndices,
            StatusCondition condition
    ) {
        Set<Integer> matchingSourceIndices = new HashSet<>();
        Set<Integer> matchingDestIndices = new HashSet<>();
        Map<Integer, Set<Integer>> matchPairs = new HashMap<>();

        performPairwiseCheck(sourceRecords, destRecords, candidateSourceIndices, candidateDestIndices, condition, matchingSourceIndices, matchingDestIndices, matchPairs);

        return new CandidateSet(matchingSourceIndices, matchingDestIndices,
                sourceRecords, destRecords, true, true, matchPairs);
    }

    private void performPairwiseCheck(List<Transactions> sourceRecords, List<Transactions> destRecords, Set<Integer> candidateSourceIndices, Set<Integer> candidateDestIndices, StatusCondition condition, Set<Integer> matchingSourceIndices, Set<Integer> matchingDestIndices, Map<Integer, Set<Integer>> matchPairs) {
        for (Integer i : candidateSourceIndices) {
            Transactions sourceTx = sourceRecords.get(i);
            Object valueA = FIELD_EXTRACTORS.getOrDefault(condition.getFieldA(), tx -> null).apply(sourceTx);

            if (valueA == null) continue;

            for (Integer j : candidateDestIndices) {
                Transactions destTx = destRecords.get(j);
                Object valueB = FIELD_EXTRACTORS.getOrDefault(condition.getFieldB(), tx -> null).apply(destTx);

                if (valueB == null) continue;

                if (evaluatePairwiseCondition(valueA, valueB, condition) && !Objects.equals(sourceTx, destTx)) {
                    matchPairs.computeIfAbsent(i, k -> new HashSet<>()).add(j);
                }
            }
        }

        for (Map.Entry<Integer, Set<Integer>> entry : matchPairs.entrySet()) {
            Integer sourceIndex = entry.getKey();
            Set<Integer> destIndices = entry.getValue();

            if (destIndices.size() > 1) {
                matchingSourceIndices.add(sourceIndex);
                matchingDestIndices.addAll(destIndices);
            } else {
                Integer destIndex = destIndices.iterator().next();
                long countMatchesForDest = matchPairs.values().stream()
                        .filter(set -> set.contains(destIndex))
                        .count();

                if (countMatchesForDest > 1 || !sourceRecords.get(sourceIndex).equals(destRecords.get(destIndex))) {
                    matchingSourceIndices.add(sourceIndex);
                    matchingDestIndices.add(destIndex);
                }
            }
        }
    }

    private boolean evaluatePairwiseCondition(Object valueA, Object valueB, StatusCondition condition) {
        try {
            boolean isSourceVsDest = Objects.equals(condition.getConditionCategory(), ReconStatus.ConditionCategory.SOURCE_VS_DESTINATION);

            return switch (condition.getOperationType()) {
                case DATE_COMPARISON -> evalDatePairwise(valueA, valueB, condition.getOperator());
                case TEXT_PREFIX -> valueA.toString().trim().startsWith(valueB.toString().trim())
                        || (isSourceVsDest && valueB.toString().trim().startsWith(valueA.toString().trim()));
                case TEXT_SUFFIX -> valueA.toString().trim().endsWith(valueB.toString().trim())
                        || (isSourceVsDest && valueB.toString().trim().endsWith(valueA.toString().trim()));
                case TEXT_CONTAINS -> valueA.toString().trim().contains(valueB.toString().trim())
                        || (isSourceVsDest && valueB.toString().trim().contains(valueA.toString().trim()));
                case TEXT_NOT_EQUALS -> !Objects.equals(valueA.toString().trim(), valueB.toString().trim());
                case AMOUNT_DIFF -> !Objects.isNull(condition.getLiteralValue()) && evalAmountDiffPairwise(valueA, valueB, condition.getOperator(), condition.getLiteralValue());
                case NUMERIC_COMPARISON -> evalNumericPairwise(valueA, valueB, condition.getOperator());
                default -> false;
            };
        } catch (Exception e) {
            return false;
        }
    }

    private boolean evalDatePairwise(Object a, Object b, String operator) {
        try {
            LocalDate dateA = convertToLocalDate(a);
            LocalDate dateB = convertToLocalDate(b);

            return switch (operator) {
                case ">" -> dateA.isAfter(dateB);
                case ">=" -> dateA.isAfter(dateB) || dateA.isEqual(dateB);
                case "<" -> dateA.isBefore(dateB);
                case "<=" -> dateA.isBefore(dateB) || dateA.isEqual(dateB);
                case "!=" -> !dateA.isEqual(dateB);
                default -> false;
            };
        } catch (Exception e) {
            return false;
        }
    }

    private boolean evalAmountDiffPairwise(Object a, Object b, String operator, String diff) {
        try {
            BigDecimal numA = toBigDecimal(a);
            BigDecimal numB = toBigDecimal(b);
            BigDecimal diffNum = toBigDecimal(diff);

            BigDecimal difference = numA.subtract(numB).abs();

            return switch (operator) {
                case ">" -> difference.compareTo(diffNum) > 0;
                case ">=" -> difference.compareTo(diffNum) >= 0;
                case "<" -> difference.compareTo(diffNum) < 0;
                case "<=" -> difference.compareTo(diffNum) <= 0;
                case "==" -> difference.compareTo(diffNum) == 0;
                case "!=" -> difference.compareTo(diffNum) != 0;
                default -> false;
            };

        } catch (Exception e) {
            return false;
        }
    }

    private boolean evalNumericPairwise(Object a, Object b, String operator) {
        try {
            BigDecimal numA = toBigDecimal(a);
            BigDecimal numB = toBigDecimal(b);

            return switch (operator) {
                case ">" -> numA.compareTo(numB) > 0;
                case ">=" -> numA.compareTo(numB) >= 0;
                case "<" -> numA.compareTo(numB) < 0;
                case "<=" -> numA.compareTo(numB) <= 0;
                case "!=" -> numA.compareTo(numB) != 0;
                default -> false;
            };

        } catch (Exception e) {
            return false;
        }
    }



    private boolean evaluateSingleCondition(Map<String, Object> record, StatusCondition condition) {
        try {
            Object valueA = record.get(condition.getFieldA());
            Object valueB = (condition.getFieldB() == null || condition.getFieldB().isBlank()) ? condition.getLiteralValue() : record.get(condition.getFieldB());

            if (valueA == null || (valueB == null && !Objects.equals(condition.getOperationType(), ReconStatus.OperationType.REGEX_PATTERN_MATCH)))
                return false;

            String trimmedValueA = valueA.toString().trim();

            return switch (condition.getOperationType()) {
                case DATE_COMPARISON -> evalDate(valueA, Objects.requireNonNull(valueB), condition.getOperator());
                case TEXT_PREFIX -> trimmedValueA.startsWith(Objects.requireNonNull(valueB).toString().trim());
                case TEXT_SUFFIX -> trimmedValueA.endsWith(Objects.requireNonNull(valueB).toString().trim());
                case TEXT_CONTAINS -> trimmedValueA.contains(Objects.requireNonNull(valueB).toString().trim());
                case TEXT_EQUALS -> Objects.equals(trimmedValueA, Objects.requireNonNull(valueB).toString().trim());
                case TEXT_NOT_EQUALS -> !Objects.equals(trimmedValueA, Objects.requireNonNull(valueB).toString().trim());
                case REGEX_PATTERN_MATCH -> evalRegex(valueA, condition);
                case NUMERIC_COMPARISON -> evalNumeric(valueA, Objects.requireNonNull(valueB), condition.getOperator());
                default -> false;
            };

        } catch (Exception e) {
            log.error("Error when evaluating single condition: {}", e.getLocalizedMessage(), e);
            return false;
        }
    }

    private boolean evalDate(Object a, Object b, String operator) {
        try {

            LocalDate dateA = convertToLocalDate(a);
            LocalDate dateB = convertToLocalDate(b);

            return switch (operator) {
                case ">" -> dateA.isAfter(dateB);
                case ">=" -> !dateA.isBefore(dateB);
                case "<" -> dateA.isBefore(dateB);
                case "<=" -> !dateA.isAfter(dateB);
                case "==" -> dateA.isEqual(dateB);
                default -> false;
            };
        } catch (Exception e) {
            log.error("Error when evaluating date value: {}", e.getLocalizedMessage(), e);
            return false;
        }
    }

    private LocalDate convertToLocalDate(Object obj) {
        if (obj instanceof Date) {
            return ((Date) obj).toInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();

        } else if (obj instanceof LocalDate) {
            return (LocalDate) obj;

        } else if (obj instanceof String) {
            String str = ((String) obj).trim();
            // Try ISO format first
            try {
                return LocalDate.parse(str);
            } catch (Exception e) {
                // Fallback
                Date date = reconHelperMethods.stringToDate(str);
                if (date != null) {
                    return date.toInstant()
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate();
                }
                throw new IllegalArgumentException("Cannot parse date: " + str);
            }
        }

        throw new IllegalArgumentException("Unsupported type: " + obj.getClass());
    }

    private boolean evalRegex(Object a, StatusCondition condition) {
        try {
            return condition.getCachedPattern().matcher(a.toString()).find();
        } catch (Exception e) {
            log.error("Error when evaluating regex: {}", e.getLocalizedMessage(), e);
            return false;
        }
    }

    private boolean evalNumeric(Object a, Object b, String operator) {
        try {
            BigDecimal numA = toBigDecimal(a);
            BigDecimal numB = toBigDecimal(b);
            return switch (operator) {
                case ">" -> numA.compareTo(numB) > 0;
                case ">=" -> numA.compareTo(numB) >= 0;
                case "<" -> numA.compareTo(numB) < 0;
                case "<=" -> numA.compareTo(numB) <= 0;
                case "==" -> numA.compareTo(numB) == 0;
                default -> false;
            };

        } catch (Exception e) {
            log.error("Error when evaluating numeric value: {}", e.getLocalizedMessage(), e);
            return false;
        }

    }

    private BigDecimal toBigDecimal(Object value) {
        String str = value.toString().trim();

        try {
            return new BigDecimal(str);
        } catch (NumberFormatException e) {
            String cleaned = str.replaceAll("[^0-9.E+e-]", "");
            return new BigDecimal(cleaned);
        }
    }

    private void populateMap(
            Transactions transaction,
            Map<Object, Map<Integer, Transactions>> map,
            String field,
            int index
    ) {
        Object key = FIELD_EXTRACTORS.getOrDefault(field, tx -> null).apply(transaction);

        if (key != null) {
            map.computeIfAbsent(key, k -> new HashMap<>()).put(index, transaction);
        }

    }

    private void populateTransactionDetailsMap(Transactions transaction, Map<String, Object> transactionDetails,
                                               List<String> columnNames) {
        for (String columnName : columnNames) {
            Object value = FIELD_EXTRACTORS.getOrDefault(columnName, tx -> null).apply(transaction);
            transactionDetails.put(columnName, value);
        }
    }

    public List<String> getColumnNames() {
        if (cachedColumnNames == null) {
            cachedColumnNames = columnRepository.findAllColumnNames();
        }
        return cachedColumnNames;
    }

}
