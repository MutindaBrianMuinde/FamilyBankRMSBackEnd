package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Repository.ColumnRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReconStatusDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.StatusConditionDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.StatusCondition;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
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
    }

    private final ReconStatusRepo reconStatusRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final AuditTrailProvider audit;
    private final ColumnRepository columnRepository;
    private volatile List<String> cachedColumnHeaderNames;
    private static final Map<String, Function<Transactions, Object>> FIELD_EXTRACTORS =
            Map.ofEntries(
                    entry("Rrn", Transactions::getRrn),
                    entry("Tran Amount", Transactions::getTranAmount),
                    entry("Debit Amount", Transactions::getDebitAmount),
                    entry("Credit Amount", Transactions::getCreditAmount),
                    entry("Fee Amount", Transactions::getFeeAmount),
                    entry("Tran Type", Transactions::getTranType),
                    entry("Tran Id", Transactions::getTranId),
                    entry("Tran Date", Transactions::getTranDate),
                    entry("Value Date", Transactions::getValueDate),
                    entry("Recon Date", Transactions::getReconDate),
                    entry("Match Date", Transactions::getMatchDate),
                    entry("Tran Remarks", Transactions::getTranRemarks),
                    entry("Exception Reason", Transactions::getExceptionReason),
                    entry("Tran Particular", Transactions::getTranParticular),
                    entry("Source", Transactions::getSource),
                    entry("Statement Account", Transactions::getStatementAccount),
                    entry("Gl Account", Transactions::getGlAccount),
                    entry("Customer Account", Transactions::getCustomerAccount),
                    entry("Phone Number", Transactions::getPhoneNumber),
                    entry("Card Number", Transactions::getCardNumber),
                    entry("Status", Transactions::getStatus),
                    entry("Description", Transactions::getDescription),

                    entry("Column A", Transactions::getColumnA),
                    entry("Column B", Transactions::getColumnB),
                    entry("Column C", Transactions::getColumnC),
                    entry("Column D", Transactions::getColumnD),
                    entry("Column E", Transactions::getColumnE),
                    entry("Column F", Transactions::getColumnF),
                    entry("Column G", Transactions::getColumnG),
                    entry("Column H", Transactions::getColumnH),
                    entry("Column I", Transactions::getColumnI),
                    entry("Column J", Transactions::getColumnJ),
                    entry("Column K", Transactions::getColumnK),
                    entry("Column L", Transactions::getColumnL),
                    entry("Column M", Transactions::getColumnM),
                    entry("Column N", Transactions::getColumnN),
                    entry("Column O", Transactions::getColumnO),
                    entry("Column P", Transactions::getColumnP),
                    entry("Column Q", Transactions::getColumnQ),
                    entry("Column R", Transactions::getColumnR),
                    entry("Column S", Transactions::getColumnS),
                    entry("Column T", Transactions::getColumnT),
                    entry("Column U", Transactions::getColumnU),
                    entry("Column V", Transactions::getColumnV),
                    entry("Column W", Transactions::getColumnW),
                    entry("Column X", Transactions::getColumnX),
                    entry("Column Y", Transactions::getColumnY),
                    entry("Column Z", Transactions::getColumnZ)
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

    public EntityResponse<Map<String, Object>> getAllReconStatuses(Pageable pageable) {
        EntityResponse<Map<String, Object>> entityResponse = new EntityResponse<>();
        Map<String, Object> response = new HashMap<>();

        Page<ReconStatus> page = reconStatusRepo.findAllRequests(pageable);
        return buildResponse(entityResponse, response, page);
    }

    public EntityResponse<Map<String, Object>> getByModuleType(Pageable pageable, Long moduleTypeId) {
        EntityResponse<Map<String, Object>> entityResponse = new EntityResponse<>();
        Map<String, Object> response = new HashMap<>();

        Page<ReconStatus> page = reconStatusRepo.findByModuleType(pageable, moduleTypeId);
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

    public EntityResponse<?> softDeleteReconStatus(Long id) {
        EntityResponse<?> response = new EntityResponse<>();

        ReconStatus reconStatus = reconStatusRepo
                .findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon Status not found!", "RECON_STATUS_NOT_FOUND"));

        log.info("Soft Deleting recon status with id {}", id);

        String user;
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            user = "SYSTEM";
        } else {
            user = authentication.getName();
        }

        reconStatus.markDeleted(user);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} (soft) deleted successfully", id);

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.DEACTIVATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("(soft) deleted recon status with ID %d", id));

        response.setMessage("Recon status deleted successfully");
        response.setStatusCode(HttpStatus.OK.value());

        return response;
    }

    public EntityResponse<?> restoreReconStatus(Long id) {
        EntityResponse<?> response = new EntityResponse<>();

        ReconStatus reconStatus = reconStatusRepo
                .findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon Status not found!", "RECON_STATUS_NOT_FOUND"));

        log.info("Restoring recon status with id {}", id);

        String user;
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            user = "SYSTEM";
        } else {
            user = authentication.getName();
        }

        reconStatus.markRestored(user);

        reconStatusRepo.save(reconStatus);

        log.info("Recon status with ID {} restored successfully", id);

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.ACTIVATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Restored recon status with ID %d", id));

        response.setMessage("Recon status restored successfully");
        response.setStatusCode(HttpStatus.OK.value());

        return response;
    }

    public EntityResponse<Map<String, Object>> search(Pageable pageable, String searchValue) {
        EntityResponse<Map<String, Object>> entityResponse = new EntityResponse<>();
        Map<String, Object> response = new HashMap<>();

        Page<ReconStatus> page = reconStatusRepo.search(pageable, searchValue);
        return buildResponse(entityResponse, response, page);
    }

    public EntityResponse<?> permanentlyDeleteReconStatus(Long id) {
        EntityResponse<?> response = new EntityResponse<>();

        reconStatusRepo.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recon Status not found!", "RECON_STATUS_NOT_FOUND"));

        log.info("Permanently deleting recon status with id {}", id);

        reconStatusRepo.deleteById(id);

        log.info("Recon status with ID {} permanently deleted successfully", id);

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.DELETE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Permanently deleted recon status with ID %d", id));

        response.setMessage("Recon status deleted successfully");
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


    public void classifyRecords(List<Transactions> sourceRecords, List<Transactions> destinationRecords, Long moduleTypeId) {
        List<ReconStatus> reconStatuses = reconStatusRepo.findActiveReconStatuses(moduleTypeId);

        Set<Integer> globalProcessedSourceIndices = new HashSet<>();
        Set<Integer> globalProcessedDestIndices = new HashSet<>();

        log.info("\n");
        log.info("------------------ PROCESSING RECON STATUSES ------------------");

        for (ReconStatus reconStatus : reconStatuses) {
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
                    false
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

            if (candidates.getSourceRecordsProcessed()) {
                for (Integer i : candidates.getSourceIndices()) {
                    sourceRecords.get(i).setStatus(reconStatus.getStatusName());
                    sourceRecords.get(i).setExceptionReason(reconStatus.getReason());
                    globalProcessedSourceIndices.add(i);
                }
            }

            if (candidates.getDestRecordsProcessed()) {
                for (Integer i : candidates.getDestIndices()) {
                    destinationRecords.get(i).setStatus(reconStatus.getStatusName());
                    destinationRecords.get(i).setExceptionReason(reconStatus.getReason());
                    globalProcessedDestIndices.add(i);
                }
            }

            log.info("----- Done Processing ReconStatus: {} -----", reconStatus.getStatusName());

        }

        log.info("------------------ DONE PROCESSING RECON STATUSES ------------------");
    }

    private CandidateSet processCondition(CandidateSet candidates, StatusCondition condition) {
        Set<Integer> newSourceIndices = new HashSet<>();
        Set<Integer> newDestIndices = new HashSet<>();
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

                if (!sourceRecordsProcessed) sourceRecordsProcessed = true;
            }
            case DESTINATION -> {
                newDestIndices = filterByCondition(
                        candidates.getDestRecords(),
                        candidates.getDestIndices(),
                        condition
                );
                newSourceIndices = candidates.getSourceIndices();

                if (!destRecordsProcessed) destRecordsProcessed = true;
            }
            case SOURCE_VS_SOURCE -> {
                newSourceIndices = filterByComparison(
                        candidates.getSourceRecords(),
                        candidates.getSourceRecords(),
                        candidates.getSourceIndices(),
                        candidates.getSourceIndices(),
                        condition
                );
                newDestIndices = candidates.getDestIndices();

                if (!sourceRecordsProcessed) sourceRecordsProcessed = true;
            }
            case DESTINATION_VS_DESTINATION -> {
                newDestIndices = filterByComparison(
                        candidates.getDestRecords(),
                        candidates.getDestRecords(),
                        candidates.getDestIndices(),
                        candidates.getDestIndices(),
                        condition
                );
                newSourceIndices = candidates.getSourceIndices();

                if (!destRecordsProcessed) destRecordsProcessed = true;
            }
            case SOURCE_VS_DESTINATION -> {
                var result = filterSourceVsDestComparison(
                        candidates.getSourceRecords(),
                        candidates.getDestRecords(),
                        candidates.getSourceIndices(),
                        candidates.getDestIndices(),
                        condition
                );
                newSourceIndices = result.getSourceIndices();
                newDestIndices = result.getDestIndices();

                if (!sourceRecordsProcessed) sourceRecordsProcessed = true;
                if (!destRecordsProcessed) destRecordsProcessed = true;
            }
        }

        return new CandidateSet(newSourceIndices, newDestIndices,
                candidates.getSourceRecords(), candidates.getDestRecords(),
                sourceRecordsProcessed, destRecordsProcessed);
    }

    private Set<Integer> filterByCondition(
            List<Transactions> records,
            Set<Integer> candidateIndices,
            StatusCondition condition
    ) {
        Set<Integer> matching = new HashSet<>();
        List<String> columnHeaderNames = getColumnHeaderNames();
        Map<String, Object> transactionDetails = new HashMap<>();

        for (Integer i : candidateIndices) {
            populateTransactionDetailsMap(records.get(i), transactionDetails, columnHeaderNames);

            if (evaluateSingleCondition(transactionDetails, condition)) {
                matching.add(i);
            }

            transactionDetails.clear();
        }

        return matching;
    }

    private Set<Integer> filterByComparison(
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

        for (Map.Entry<Object, Map<Integer, Transactions>> entry : mapA.entrySet()) {
            Object key = entry.getKey();
            Map<Integer, Transactions> valueA = entry.getValue();

            if (mapB.containsKey(key)) {
                Map<Integer, Transactions> valueB = mapB.get(key);

                if (valueA.size() > 1 || valueB.size() > 1 ||
                        !Objects.equals(valueA.values().iterator().next(), valueB.values().iterator().next())) {
                    matchingIndices.addAll(valueA.keySet());
                    matchingIndices.addAll(valueB.keySet());
                }
            }
        }

        return matchingIndices;
    }

    private CandidateSet filterSourceVsDestComparison(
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

        for (Map.Entry<Object, Map<Integer, Transactions>> entry : mapSource.entrySet()) {
            Object key = entry.getKey();
            Map<Integer, Transactions> valueSource = entry.getValue();

            if (mapDest.containsKey(key)) {
                Map<Integer, Transactions> valueDest = mapDest.get(key);

                if (valueSource.size() > 1 || valueDest.size() > 1 ||
                        !Objects.equals(valueSource.values().iterator().next(), valueDest.values().iterator().next())) {
                    matchingSourceIndices.addAll(valueSource.keySet());
                    matchingDestIndices.addAll(valueDest.keySet());
                }
            }
        }

        return new CandidateSet(matchingSourceIndices, matchingDestIndices, sourceRecords, destRecords, true, true);
    }

    private boolean evaluateSingleCondition(Map<String, Object> record, StatusCondition condition) {
        try {
            Object valueA = record.get(condition.getFieldA());
            Object valueB = condition.getFieldB() == null ? condition.getLiteralValue() : record.get(condition.getFieldB());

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
            LocalDate dateA = LocalDate.parse(a.toString().trim().split("\\s+")[0].trim());
            LocalDate dateB = LocalDate.parse(b.toString().trim().split("\\s+")[0].trim());
            return switch (operator) {
                case ">" -> dateA.isAfter(dateB);
                case ">=" -> dateA.isAfter(dateB) || dateA.isEqual(dateB);
                case "<" -> dateA.isBefore(dateB);
                case "<=" -> dateA.isBefore(dateB) || dateA.isEqual(dateB);
                case "==" -> dateA.isEqual(dateB);
                default -> false;
            };

        } catch (Exception e) {
            log.error("Error when evaluating date value: {}", e.getLocalizedMessage(), e);
            return false;
        }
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
            BigDecimal numA = new BigDecimal(a.toString()
                    .replaceAll("[^0-9.-]", ""));
            BigDecimal numB = new BigDecimal(b.toString()
                    .replaceAll("[^0-9.-]", ""));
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
                                               List<String> columnHeaderNames) {
        for (String headerName : columnHeaderNames) {
            Object value = FIELD_EXTRACTORS.getOrDefault(headerName, tx -> null).apply(transaction);
            transactionDetails.put(headerName, value);
        }
    }

    public List<String> getColumnHeaderNames() {
        if (cachedColumnHeaderNames == null) {
            cachedColumnHeaderNames = columnRepository.findAllHeaderNames();
        }
        return cachedColumnHeaderNames;
    }

}
