package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Repository.ColumnRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReconStatusDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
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

import static java.util.Map.entry;

@Service
@Slf4j
@RequiredArgsConstructor
public class ReconStatusService {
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
        reconStatus.setOperationType(reconStatusDTO.getOperationType());
        reconStatus.setRuleCategory(reconStatusDTO.getRuleCategory());
        reconStatus.setFieldA(reconStatusDTO.getFieldA());
        reconStatus.setOperator(reconStatusDTO.getOperator());
        reconStatus.setFieldB(reconStatusDTO.getFieldB());
        reconStatus.setLiteralValue(reconStatusDTO.getLiteralValue());
        reconStatus.setPriority(reconStatusDTO.getPriority());
        moduleType.addReconStatus(reconStatus);

        ReconStatus savedReconStatus = reconStatusRepo.save(reconStatus);

        log.info("Recon status created successfully with ID: {}", savedReconStatus.getId());

        audit.log("RECON_STATUS_CONFIG",
                AuditEventType.CREATE,
                AuditEventStatus.SUCCESS,
                null,
                String.format("Added recon status '%s' for %s module", savedReconStatus.getStatusName(), moduleType.getModuleName()));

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
        reconStatus.setOperationType(reconStatusDTO.getOperationType());
        reconStatus.setRuleCategory(reconStatusDTO.getRuleCategory());
        reconStatus.setFieldA(reconStatusDTO.getFieldA());
        reconStatus.setOperator(reconStatusDTO.getOperator());
        reconStatus.setFieldB(reconStatusDTO.getFieldB());
        reconStatus.setLiteralValue(reconStatusDTO.getLiteralValue());
        reconStatus.setPriority(reconStatusDTO.getPriority());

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

        Set<Integer> processedSourceIndices = new HashSet<>();
        Set<Integer> processedDestIndices = new HashSet<>();

        for (ReconStatus reconStatus : reconStatuses) {

            switch (reconStatus.getRuleCategory()) {
                case SOURCE -> processSourceOnly(sourceRecords, processedSourceIndices, reconStatus);
                case DESTINATION -> processDestOnly(destinationRecords, processedDestIndices, reconStatus);
                case SOURCE_VS_SOURCE -> processSourceVsSource(sourceRecords, processedSourceIndices, reconStatus);
                case DESTINATION_VS_DESTINATION ->
                        processDestVsDest(destinationRecords, processedDestIndices, reconStatus);
                case SOURCE_VS_DESTINATION ->
                        processSourceVsDest(sourceRecords, processedSourceIndices, destinationRecords, processedDestIndices, reconStatus);
            }

        }

    }

    private void processSourceVsDest(List<Transactions> sourceRecords, Set<Integer> processedSourceIndices, List<Transactions> destinationRecords, Set<Integer> processedDestIndices, ReconStatus reconStatus) {
        if (reconStatus.getFieldA() != null && reconStatus.getFieldB() != null) {

            Map<Object, Map<Integer, Transactions>> mapA = new HashMap<>();
            Map<Object, Map<Integer, Transactions>> mapB = new HashMap<>();

            for (int i = 0; i < sourceRecords.size(); i++) {
                if (!processedSourceIndices.contains(i)) {
                    populateMap(sourceRecords.get(i), mapA, reconStatus.getFieldA(), i);
                }
            }

            for (int i = 0; i < destinationRecords.size(); i++) {
                if (!processedDestIndices.contains(i)) {
                    populateMap(destinationRecords.get(i), mapB, reconStatus.getFieldB(), i);
                }
            }

            switch (reconStatus.getOperationType()) {
                case DATE_COMPARISON, TEXT_EQUALS, NUMERIC_COMPARISON ->
                        evalMatchingFields(mapA, mapB, sourceRecords, destinationRecords, processedSourceIndices, processedDestIndices, reconStatus);
            }

        }
    }

    private void processDestVsDest(List<Transactions> destinationRecords, Set<Integer> processedDestIndices, ReconStatus reconStatus) {
        processSourceVsSourceOrDestVsDest(destinationRecords, processedDestIndices, reconStatus);
    }

    private void processSourceVsSource(List<Transactions> sourceRecords, Set<Integer> processedSourceIndices, ReconStatus reconStatus) {
        processSourceVsSourceOrDestVsDest(sourceRecords, processedSourceIndices, reconStatus);
    }

    private void processDestOnly(List<Transactions> destinationRecords, Set<Integer> processedDestIndices, ReconStatus reconStatus) {
        processSourceOrDestOnly(destinationRecords, processedDestIndices, reconStatus);
    }

    private void processSourceOnly(List<Transactions> sourceRecords, Set<Integer> processedSourceIndices, ReconStatus reconStatus) {
        processSourceOrDestOnly(sourceRecords, processedSourceIndices, reconStatus);

    }

    private void processSourceOrDestOnly(List<Transactions> records, Set<Integer> processedIndices, ReconStatus reconStatus) {
        List<String> columnHeaderNames = getColumnHeaderNames();
        Map<String, Object> transactionDetails = new HashMap<>();

        for (int i = 0; i < records.size(); i++) {

            if (!processedIndices.contains(i)) {
                populateTransactionDetailsMap(records.get(i), transactionDetails, columnHeaderNames);

                if (evaluateStatusForSingleTransaction(transactionDetails, reconStatus)) {
                    records.get(i).setStatus(reconStatus.getStatusName());
                    records.get(i).setExceptionReason(reconStatus.getReason());
                    processedIndices.add(i);
                }

                transactionDetails.clear();
            }

        }
    }

    private void processSourceVsSourceOrDestVsDest(List<Transactions> records, Set<Integer> processedIndices, ReconStatus reconStatus) {
        if (reconStatus.getFieldA() != null && reconStatus.getFieldB() != null) {

            Map<Object, Map<Integer, Transactions>> mapA = new HashMap<>();
            Map<Object, Map<Integer, Transactions>> mapB = new HashMap<>();

            for (int i = 0; i < records.size(); i++) {
                if (!processedIndices.contains(i)) {
                    populateMap(records.get(i), mapA, reconStatus.getFieldA(), i);
                    populateMap(records.get(i), mapB, reconStatus.getFieldB(), i);
                }
            }

            switch (reconStatus.getOperationType()) {
                case DATE_COMPARISON, TEXT_EQUALS, NUMERIC_COMPARISON ->
                        evalMatchingFields(mapA, mapB, records, records, processedIndices, processedIndices, reconStatus);
            }
            ;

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

    private boolean evaluateStatusForSingleTransaction(Map<String, Object> record, ReconStatus reconStatus) {
        try {
            Object valueA = record.get(reconStatus.getFieldA());
            Object valueB = reconStatus.getFieldB() == null ? reconStatus.getLiteralValue() : record.get(reconStatus.getFieldB());

            if (valueA == null || (valueB == null && !Objects.equals(reconStatus.getOperationType(), ReconStatus.OperationType.REGEX_PATTERN_MATCH)))
                return false;

            String trimmedValueA = valueA.toString().trim();

            return switch (reconStatus.getOperationType()) {
                case DATE_COMPARISON -> evalDate(valueA, Objects.requireNonNull(valueB), reconStatus.getOperator());
                case TEXT_PREFIX -> trimmedValueA.startsWith(Objects.requireNonNull(valueB).toString().trim());
                case TEXT_SUFFIX -> trimmedValueA.endsWith(Objects.requireNonNull(valueB).toString().trim());
                case TEXT_CONTAINS -> trimmedValueA.contains(Objects.requireNonNull(valueB).toString().trim());
                case TEXT_EQUALS -> Objects.equals(trimmedValueA, Objects.requireNonNull(valueB).toString().trim());
                case TEXT_NOT_EQUALS -> !Objects.equals(trimmedValueA, Objects.requireNonNull(valueB).toString().trim());
                case REGEX_PATTERN_MATCH -> evalRegex(valueA, reconStatus);
                case NUMERIC_COMPARISON -> evalNumeric(valueA, Objects.requireNonNull(valueB), reconStatus.getOperator());
                default -> false;
            };

        } catch (Exception e) {
            log.error("Error when evaluating status for singlet transaction: {}", e.getLocalizedMessage(), e);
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

    private boolean evalRegex(Object a, ReconStatus reconStatus) {
        try {
            return reconStatus.getCachedPattern().matcher(a.toString()).find();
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

    private void evalMatchingFields(Map<Object, Map<Integer, Transactions>> mapA,
                                    Map<Object, Map<Integer, Transactions>> mapB,
                                    List<Transactions> recordsA,
                                    List<Transactions> recordsB,
                                    Set<Integer> processedIndicesA,
                                    Set<Integer> processedIndicesB,
                                    ReconStatus reconStatus) {

        Object key;
        Map<Integer, Transactions> valueA;
        Map<Integer, Transactions> valueB;
        Set<Integer> indicesA = new HashSet<>();
        Set<Integer> indicesB = new HashSet<>();

        for (Map.Entry<Object, Map<Integer, Transactions>> entry : mapA.entrySet()) {
            key = entry.getKey();
            valueA = entry.getValue();

            if (mapB.containsKey(key)) {
                valueB = mapB.get(key);

                if (valueA.size() > 1
                        || valueB.size() > 1
                        || !Objects.equals(valueA.values().iterator().next(), valueB.values().iterator().next())) { //Meanwhile before we add condition chaining

                    indicesA.addAll(valueA.keySet());
                    indicesB.addAll(valueB.keySet());
                }
            }
        }

        for (Integer i : indicesA) {
            recordsA.get(i).setStatus(reconStatus.getStatusName());
            recordsA.get(i).setExceptionReason(reconStatus.getReason());
            processedIndicesA.add(i);
        }

        for (Integer i : indicesB) {
            recordsB.get(i).setStatus(reconStatus.getStatusName());
            recordsB.get(i).setExceptionReason(reconStatus.getReason());
            processedIndicesB.add(i);
        }

    }

    public List<String> getColumnHeaderNames() {
        if (cachedColumnHeaderNames == null) {
            cachedColumnHeaderNames = columnRepository.findAllHeaderNames();
        }
        return cachedColumnHeaderNames;
    }

}
