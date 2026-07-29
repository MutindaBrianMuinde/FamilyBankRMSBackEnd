package co.ke.emtechhousee.emtr.Summary.Service;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigCreateRequest;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigResponseDTO;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigUpdateRequest;
import co.ke.emtechhousee.emtr.Summary.Models.SummaryConfig;
import co.ke.emtechhousee.emtr.Summary.Repository.SummaryConfigRepository;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class SummaryConfigService {

    private final SummaryConfigRepository summaryConfigRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final UserService userService;
    private final ObjectMapper objectMapper;
    private final ReconStatusRepo reconStatusRepo;

    @Transactional
    public ResponseEntity<EntityResponse<?>> create(SummaryConfigCreateRequest request) {
        try {
            ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
            validateNoDuplicateOutputNames(request.getSummaryComputationTree());
            validateDerivedWorksheetCells(request.getSummaryComputationTree());

            String summaryScope = normalizeSummaryScope(request.getSummaryScope());
            String branchMode = normalizeBranchMode(moduleType, request.getBranchMode());
            Long glMaintenanceId = "PER_GL".equalsIgnoreCase(summaryScope) ? request.getGlMaintenanceId() : null;
            List<Long> requestedGlIds = normalizeGlIds(summaryScope, glMaintenanceId, request.getGlMaintenanceIds());

            enforceSummaryScopeUniqueness(null, moduleType.getId(), summaryScope, branchMode, requestedGlIds);

            SummaryConfig config = SummaryConfig.builder()
                    .moduleType(moduleType)
                    .summaryComputationTree(toJson(request.getSummaryComputationTree()))
                    .customBalances(toJson(request.getCustomBalances()))
                    .balances(toJson(request.getBalances()))
                    .statuses(toJson(request.getStatuses()))
                    .movementSection(toJsonSafe(request.getMovementSection()))
                    .submissionSource(request.getSubmissionSource())
                    .summaryScope(summaryScope)
                    .branchMode(branchMode)
                    .glMaintenanceId(glMaintenanceId)
                    .glMaintenanceIds(toJsonSafe(request.getGlMaintenanceIds()))
                    .headerConfig(toJsonSafe(request.getHeaderConfig()))
                    .headerOrientation(normalizeHeaderOrientation(request.getHeaderOrientation()))
                    .isActive(true)
                    .createdBy(userService.getFullNameOrEmail())
                    .createdAt(new Date())
                    .build();

            summaryConfigRepo.save(config);

            EntityResponse<SummaryConfig> response = EntityResponse.<SummaryConfig>builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configuration created successfully")
                    .build();

            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.BAD_REQUEST.value())
                    .message(e.getMessage())
                    .entity(null)
                    .build();
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
        } catch (Exception e) {
            log.error("Error creating summary configuration", e);

            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to create summary configuration: " + e.getMessage())
                    .entity(null)
                    .build();

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }


    private String toJson(Object tree) {
        try {
            return objectMapper.writeValueAsString(tree);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize summary computation tree", e);
        }
    }

    // get all summary configs
    public ResponseEntity<EntityResponse<?>> getAll() {
        try {
            List<SummaryConfigResponseDTO> configs = summaryConfigRepo.findAll().stream().map(this::toResponse).toList();

            EntityResponse<?> response = EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configurations retrieved successfully")
                    .entity(configs)
                    .build();

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Error retrieving summary configurations", e);

            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to retrieve summary configurations")
                    .entity(null)
                    .build();

            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorResponse);
        }
    }


    public SummaryConfigResponseDTO toResponse(SummaryConfig config) {

        SummaryConfigResponseDTO dto = new SummaryConfigResponseDTO();
        dto.setId(config.getId());
        dto.setModuleTypeId(config.getModuleType().getId());
        dto.setIsActive(config.getIsActive());
        dto.setSubmissionSource(config.getSubmissionSource());
        dto.setSummaryScope(config.getSummaryScope());
        dto.setBranchMode(normalizeBranchMode(config.getModuleType(), config.getBranchMode()));
        dto.setGlMaintenanceId(config.getGlMaintenanceId());
        dto.setGlMaintenanceIds(readLongList(config.getGlMaintenanceIds()));
        dto.setHeaderConfig(readJsonSafely(config.getHeaderConfig()));
        dto.setHeaderOrientation(config.getHeaderOrientation());
        dto.setCreatedBy(config.getCreatedBy());
        dto.setCreatedAt(config.getCreatedAt());
        dto.setUpdatedBy(config.getUpdatedBy());
        dto.setUpdatedAt(config.getUpdatedAt());

        try {
            dto.setSummaryComputationTree(
                    objectMapper.readValue(config.getSummaryComputationTree(), Object.class)
            );
            dto.setCustomBalances(readJsonSafely(config.getCustomBalances()));
            dto.setBalances(readJsonSafely(config.getBalances()));
            dto.setStatuses(readJsonSafely(config.getStatuses()));
            dto.setMovementSection(readJsonSafely(config.getMovementSection()));
        } catch (Exception e) {
            throw new RuntimeException("Invalid computation tree JSON", e);
        }

        return dto;
    }

    @Transactional
    public ResponseEntity<EntityResponse<?>> updateConfig(Long id, SummaryConfigUpdateRequest request) {
        try {
            SummaryConfig config = summaryConfigRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Summary config not found"));

            if (request.getModuleTypeId() != null) {
                ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId()).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
                config.setModuleType(moduleType);
            }

            if (request.getSummaryComputationTree() != null) {
                validateNoDuplicateOutputNames(request.getSummaryComputationTree());
                validateDerivedWorksheetCells(request.getSummaryComputationTree());
                config.setSummaryComputationTree(toJson(request.getSummaryComputationTree()));
            }
            if (request.getCustomBalances() != null){
                config.setCustomBalances(toJson(request.getCustomBalances()));
            }
            if (request.getBalances() != null) {
                config.setBalances(toJson(request.getBalances()));
            }
            if (request.getStatuses() != null) {
                config.setStatuses(toJson(request.getStatuses()));
            }
            if (request.getMovementSection() != null) {
                config.setMovementSection(toJson(request.getMovementSection()));
            }
            if (request.getSubmissionSource() != null) {
                config.setSubmissionSource(request.getSubmissionSource());
            }
            if (request.getSummaryScope() != null) {
                String scope = normalizeSummaryScope(request.getSummaryScope());
                config.setSummaryScope(scope);
                if (!"PER_GL".equalsIgnoreCase(scope)) {
                    config.setGlMaintenanceId(null);
                    config.setGlMaintenanceIds(null);
                }
            }
            config.setBranchMode(normalizeBranchMode(
                    config.getModuleType(),
                    request.getBranchMode() != null ? request.getBranchMode() : config.getBranchMode()
            ));
            if (request.getGlMaintenanceId() != null) {
                config.setGlMaintenanceId(request.getGlMaintenanceId());
            }
            if (request.getGlMaintenanceIds() != null) {
                config.setGlMaintenanceIds(toJsonSafe(request.getGlMaintenanceIds()));
            }
            List<Long> requestedGlIds = normalizeGlIds(
                    config.getSummaryScope(),
                    config.getGlMaintenanceId(),
                    request.getGlMaintenanceIds() != null ? request.getGlMaintenanceIds() : readLongList(config.getGlMaintenanceIds())
            );
            enforceSummaryScopeUniqueness(
                    config.getId(),
                    config.getModuleType().getId(),
                    config.getSummaryScope(),
                    normalizeBranchMode(config.getModuleType(), config.getBranchMode()),
                    requestedGlIds
            );
            if (request.getHeaderConfig() != null) {
                config.setHeaderConfig(toJsonSafe(request.getHeaderConfig()));
            }
            if (request.getHeaderOrientation() != null) {
                config.setHeaderOrientation(normalizeHeaderOrientation(request.getHeaderOrientation()));
            }

            if (request.getIsActive() != null) {
                config.setIsActive(request.getIsActive());
            }

            config.setUpdatedBy(userService.getFullNameOrEmail());
            config.setUpdatedAt(new Date());

            SummaryConfig updated = summaryConfigRepo.save(config);

            EntityResponse<SummaryConfigResponseDTO> response = EntityResponse.<SummaryConfigResponseDTO>builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configuration updated successfully")
                    .entity(toResponse(updated))
                    .build();

            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.BAD_REQUEST.value())
                    .message(e.getMessage())
                    .entity(null)
                    .build();
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
        } catch (Exception e) {
            log.error("Error updating summary configuration", e);
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to update summary configuration: " + e.getMessage())
                    .entity(null)
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    private String normalizeSummaryScope(String summaryScope) {
        if (summaryScope == null || summaryScope.isBlank()) {
            return "GENERAL";
        }
        return summaryScope.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeBranchMode(ModuleType moduleType, String branchMode) {
        if (!isBranchModule(moduleType)) {
            return "ACCUMULATED";
        }
        if (branchMode == null || branchMode.isBlank()) {
            return "ACCUMULATED";
        }
        String normalized = branchMode.trim().toUpperCase(Locale.ROOT);
        return "PER_BRANCH".equals(normalized) ? "PER_BRANCH" : "ACCUMULATED";
    }

    private List<Long> normalizeGlIds(String scope, Long glMaintenanceId, List<Long> glMaintenanceIds) {
        if (!"PER_GL".equalsIgnoreCase(scope)) {
            return List.of();
        }
        if (glMaintenanceIds != null && !glMaintenanceIds.isEmpty()) {
            return glMaintenanceIds.stream().filter(Objects::nonNull).toList();
        }
        if (glMaintenanceId != null) {
            return List.of(glMaintenanceId);
        }
        return List.of();
    }

    private String normalizeHeaderOrientation(String headerOrientation) {
        if (headerOrientation == null || headerOrientation.isBlank()) {
            return "HORIZONTAL";
        }
        String value = headerOrientation.trim().toUpperCase(Locale.ROOT);
        return "VERTICAL".equals(value) ? "VERTICAL" : "HORIZONTAL";
    }

    private void enforceSummaryScopeUniqueness(Long currentId, Long moduleTypeId, String scope, String branchMode, List<Long> requestedGlIds) {
        List<SummaryConfig> existing = summaryConfigRepo.findAllByModuleTypeIdAndSummaryScope(moduleTypeId, scope);
        if (existing == null || existing.isEmpty()) {
            return;
        }

        for (SummaryConfig config : existing) {
            if (currentId != null && currentId.equals(config.getId())) {
                continue;
            }

            String existingBranchMode = normalizeBranchMode(config.getModuleType(), config.getBranchMode());
            if (!Objects.equals(existingBranchMode, branchMode)) {
                continue;
            }

            if (!"PER_GL".equalsIgnoreCase(scope)) {
                throw new IllegalStateException("A " + scope + " summary configuration already exists for this module and branch mode " + branchMode);
            }

            List<Long> existingIds = new ArrayList<>();
            if (config.getGlMaintenanceId() != null) {
                existingIds.add(config.getGlMaintenanceId());
            }
            existingIds.addAll(readLongList(config.getGlMaintenanceIds()));

            boolean overlaps = requestedGlIds.stream().anyMatch(existingIds::contains);
            if (overlaps) {
                throw new IllegalStateException("A PER_GL summary configuration already exists for one or more selected GLs under branch mode " + branchMode);
            }
        }
    }

    private boolean isBranchModule(ModuleType moduleType) {
        return moduleType != null && moduleType.getReconType() == ReconType.BRANCH;
    }

    private String toJsonSafe(Object value) {
        if (value == null) {
            return null;
        }
        return toJson(value);
    }

    @SuppressWarnings("unchecked")
    private void validateNoDuplicateOutputNames(Map<String, Object> summaryComputationTree) {
        if (summaryComputationTree == null || summaryComputationTree.isEmpty()) {
            return;
        }

        Set<String> duplicates = new LinkedHashSet<>();
        Map<String, String> calculationNames = new LinkedHashMap<>();
        Map<String, String> worksheetNames = new LinkedHashMap<>();

        Object calculationsObj = summaryComputationTree.get("calculations");
        if (calculationsObj instanceof List<?> calculations) {
            for (Object calculationObj : calculations) {
                if (!(calculationObj instanceof Map<?, ?> rawCalculation)) {
                    continue;
                }
                String computedName = Objects.toString(rawCalculation.get("computed_name"), "").trim();
                registerOutputName(computedName, calculationNames, duplicates);
            }
        }

        Object sheetObj = summaryComputationTree.get("sheet");
        if (sheetObj instanceof Map<?, ?> rawSheet) {
            Object cellsObj = rawSheet.get("cells");
            if (cellsObj instanceof Map<?, ?> rawCells) {
                for (Object cellObj : rawCells.values()) {
                    if (!(cellObj instanceof Map<?, ?> rawCell)) {
                        continue;
                    }
                    String outputName = Objects.toString(rawCell.get("outputName"), "").trim();
                    registerOutputName(outputName, worksheetNames, duplicates);
                }
            }
        }

        if (!duplicates.isEmpty()) {
            throw new IllegalArgumentException("Duplicate output names detected: " + String.join(", ", duplicates));
        }
    }

    private void registerOutputName(String outputName, Map<String, String> firstSeen, Set<String> duplicates) {
        if (outputName == null || outputName.isBlank()) {
            return;
        }
        String normalized = normalizeOutputName(outputName);
        if (normalized.isBlank()) {
            return;
        }
        if (firstSeen.containsKey(normalized)) {
            duplicates.add(firstSeen.get(normalized));
        } else {
            firstSeen.put(normalized, outputName.trim());
        }
    }

    private String normalizeOutputName(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    @SuppressWarnings("unchecked")
    private void validateDerivedWorksheetCells(Map<String, Object> summaryComputationTree) {
        if (summaryComputationTree == null || summaryComputationTree.isEmpty()) {
            return;
        }

        Object sheetObj = summaryComputationTree.get("sheet");
        if (!(sheetObj instanceof Map<?, ?> rawSheet)) {
            return;
        }
        Object cellsObj = rawSheet.get("cells");
        if (!(cellsObj instanceof Map<?, ?> rawCells)) {
            return;
        }

        for (Map.Entry<?, ?> entry : rawCells.entrySet()) {
            String address = Objects.toString(entry.getKey(), "");
            if (!(entry.getValue() instanceof Map<?, ?> rawCell)) {
                continue;
            }

            String kind = Objects.toString(rawCell.get("kind"), "").trim();
            if (!"derived".equalsIgnoreCase(kind)) {
                continue;
            }

            String source = Objects.toString(rawCell.get("source"), "").trim();
            if (!isValidDerivedSourcePayload(source)) {
                throw new IllegalArgumentException("Invalid derived value payload at worksheet cell " + address);
            }
        }
    }

    private boolean isValidDerivedSourcePayload(String rawSource) {
        if (rawSource == null) {
            return false;
        }
        String raw = rawSource.trim();
        if (!raw.startsWith("derived::")) {
            return false;
        }

        String payload = raw.substring("derived::".length());
        if (payload.isBlank()) {
            return false;
        }

        boolean hasValue = false;
        String[] tokens = payload.split("\\|\\|");
        for (String token : tokens) {
            if (token == null || token.isBlank()) {
                continue;
            }
            String trimmed = token.trim();
            if (trimmed.startsWith("op=")) {
                String operator = decodeDerivedToken(trimmed.substring("op=".length()));
                if (!isSupportedDerivedOperator(operator)) {
                    return false;
                }
                continue;
            }
            if (trimmed.startsWith("value=")) {
                String value = decodeDerivedToken(trimmed.substring("value=".length()));
                if (value == null || value.isBlank()) {
                    return false;
                }
                hasValue = true;
            }
        }

        return hasValue;
    }

    private String decodeDerivedToken(String encoded) {
        try {
            return java.net.URLDecoder.decode(encoded, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception exception) {
            return null;
        }
    }

    private boolean isSupportedDerivedOperator(String operator) {
        return "plus".equals(operator) || "minus".equals(operator) || "multiple".equals(operator) || "divide".equals(operator);
    }

    @SuppressWarnings("unchecked")
    private List<Long> readLongList(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            List<?> parsed = objectMapper.readValue(raw, List.class);
            return parsed.stream()
                    .map(value -> {
                        if (value instanceof Number number) {
                            return number.longValue();
                        }
                        try {
                            return Long.parseLong(Objects.toString(value, "0"));
                        } catch (Exception e) {
                            return null;
                        }
                    })
                    .filter(Objects::nonNull)
                    .toList();
        } catch (Exception e) {
            log.warn("Failed to parse glMaintenanceIds JSON", e);
            return List.of();
        }
    }

    @Transactional
    public ResponseEntity<EntityResponse<?>> deleteConfig(Long id) {
        try {
            SummaryConfig config = summaryConfigRepo.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Summary config not found"));

            summaryConfigRepo.delete(config);

            EntityResponse<Object> response = EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configuration deleted successfully")
                    .entity(null)
                    .build();

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Error deleting summary configuration", e);
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to delete summary configuration: " + e.getMessage())
                    .entity(null)
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

     private Object transformComputationTree(String json, Long moduleTypeId, String balancesJson, String statusesJson) {
        try {
            var tree = objectMapper.readValue(json, java.util.Map.class);

            if (tree.containsKey("calculations")) {
                Object storedBalances = readJsonSafely(balancesJson);
                Object storedStatuses = readJsonSafely(statusesJson);
                if (!tree.containsKey("balances") && storedBalances != null) {
                    tree.put("balances", storedBalances);
                }
                if (!tree.containsKey("statuses") && storedStatuses != null) {
                    tree.put("statuses", storedStatuses);
                }
                return tree;
            }

            java.util.List<java.util.Map<String, String>> balances = new java.util.ArrayList<>();
            java.util.List<java.util.Map<String, String>> statuses = new java.util.ArrayList<>();
            java.util.List<java.util.Map<String, Object>> calculations = new java.util.ArrayList<>();

            // collect value keys in numeric order
            java.util.List<String> valueKeys = new java.util.ArrayList<>();
            for (Object k : tree.keySet()) {
                String key = k.toString();
                if (key.startsWith("value_")) valueKeys.add(key);
            }
            valueKeys.sort((a, b) -> {
                try {
                    int ai = Integer.parseInt(a.split("_")[1]);
                    int bi = Integer.parseInt(b.split("_")[1]);
                    return Integer.compare(ai, bi);
                } catch (Exception e) {
                    return a.compareTo(b);
                }
            });

            java.util.List<java.util.Map<String, String>> operands = new java.util.ArrayList<>();

            for (int idx = 0; idx < valueKeys.size(); idx++) {
                String valueKey = valueKeys.get(idx);
                String source = String.valueOf(tree.get(valueKey));
                String operatorKey = "operator_" + (idx + 1);
                String operator = tree.containsKey(operatorKey) ? String.valueOf(tree.get(operatorKey)) : "";

                // detect balances
                if (source.startsWith("balance_")) {
                    // format: balance_{type_parts...}_{from}
                    String[] bparts = source.split("_");
                    if (bparts.length >= 3) {
                        String from = bparts[bparts.length - 1].toUpperCase();
                        // type is the middle parts between 'balance' and the last segment
                        StringBuilder typeSb = new StringBuilder();
                        for (int i = 1; i < bparts.length - 1; i++) {
                            if (typeSb.length() > 0) typeSb.append("_");
                            typeSb.append(bparts[i]);
                        }
                        String type = typeSb.toString().toUpperCase();
                        java.util.Map<String, String> bal = new java.util.HashMap<>();
                        bal.put("type", type);
                        bal.put("from", from);
                        balances.add(bal);
                    } else if (bparts.length == 2) {
                        // fallback: balance_{from}
                        String from = bparts[1].toUpperCase();
                        java.util.Map<String, String> bal = new java.util.HashMap<>();
                        bal.put("type", "");
                        bal.put("from", from);
                        balances.add(bal);
                    }
                }

                // detect statuses
                if (source.startsWith("status_")) {
                    // status_{name}_{from}
                    String[] parts = source.split("_");
                    String statusName = parts.length >= 2 ? parts[1] : "";
                    String fromRaw = parts.length >= 3 ? parts[2] : "";
                    String from = fromRaw.toUpperCase();
                    java.util.Map<String, String> st = new java.util.HashMap<>();
                    // lookup status id from repo using statusName, moduleTypeId and conditionCategory (source)
                    try {
                        java.util.Optional<Long> optId = reconStatusRepo.findStatusIdByStatusNameAndModuleTypeIdAndConditionCategory(statusName, moduleTypeId, fromRaw);
                        st.put("statusId", optId.map(String::valueOf).orElse(""));
                    } catch (Exception ex) {
                        st.put("statusId", "");
                    }
                    st.put("from", from);
                    st.put("statusName", statusName.isEmpty() ? "" : statusName.substring(0,1).toUpperCase() + statusName.substring(1));
                    statuses.add(st);
                }

                String op = operator;
                if (source.startsWith("status_")) op = "ASSIGN_RESULT";

                java.util.Map<String, String> operand = new java.util.HashMap<>();
                operand.put("source", source);
                operand.put("operator", op);
                operands.add(operand);
            }

            // computed name: take first computed_value_name_1 if present
            String computedName = null;
            for (int i = 1; i <= 5; i++) {
                String key = "computed_value_name_" + i;
                if (tree.containsKey(key)) {
                    Object v = tree.get(key);
                    if (v != null) {
                        computedName = String.valueOf(v).toLowerCase();
                        break;
                    }
                }
            }

            java.util.Map<String, Object> calc = new java.util.HashMap<>();
            calc.put("operands", operands);
            calc.put("computed_name", computedName == null ? "" : computedName);
            calculations.add(calc);

            java.util.Map<String, Object> result = new java.util.HashMap<>();
            result.put("balances", balances);
            Object storedStatuses = readJsonSafely(statusesJson);
            if (storedStatuses instanceof List<?> storedStatusList && !storedStatusList.isEmpty()) {
                result.put("statuses", storedStatuses);
            } else {
                result.put("statuses", statuses);
            }
            result.put("calculations", calculations);

            return result;
        } catch (Exception e) {
            log.error("Error transforming computation tree", e);
            try {
                return objectMapper.readValue(json, Object.class);
            } catch (Exception ex) {
                return json;
            }
         }
     }

     public ResponseEntity<EntityResponse<?>> getById(Long id) {
         try {
             SummaryConfig config = summaryConfigRepo.findById(id)
                     .orElseThrow(() -> new ResourceNotFoundException("Summary config not found"));

             SummaryConfigResponseDTO dto = toResponse(config);

             // transform the computation tree into a structured representation for getById
             try {
                 dto.setSummaryComputationTree(
                         transformComputationTree(
                                 config.getSummaryComputationTree(),
                                 config.getModuleType().getId(),
                                 config.getBalances(),
                                 config.getStatuses()
                         )
                 );
             } catch (Exception ignore) {
                 // keep original if transform fails
             }

             EntityResponse<?> response = EntityResponse.builder()
                     .statusCode(HttpStatus.OK.value())
                     .message("Summary configuration retrieved successfully")
                     .entity(dto)
                     .build();

             return ResponseEntity.ok(response);
         } catch (Exception e) {
             log.error("Error retrieving summary configuration", e);
             EntityResponse<Object> errorResponse = EntityResponse.builder()
                     .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                     .message("Failed to retrieve summary configuration: " + e.getMessage())
                     .entity(null)
                     .build();
             return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
         }
     }

    private Object readJsonSafely(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            log.warn("Failed to deserialize JSON field, returning raw value");
            return json;
        }
    }
}
