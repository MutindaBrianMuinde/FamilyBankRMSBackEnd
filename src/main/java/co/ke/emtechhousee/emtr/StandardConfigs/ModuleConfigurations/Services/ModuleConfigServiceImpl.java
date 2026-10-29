package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.annotation.CustomAuthenticationToken;
import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher.PolicyEnforcer;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.ModuleResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.*;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.GLReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.GlReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ModuleConfigServiceImpl implements ModuleConfigService {
    private final ModuleTypeRepo moduleTypeRepo;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final ModuleSessionRepository moduleSessionRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final AuditTrailProvider audit;
    private final PolicyEnforcer policyEnforcer;
    private final ObjectMapper objectMapper;
    private final ReconMgtService reconMgtService;
    private final GlReconMgtRepo glReconMgtRepo;

    public void create(ModuleRequestDTO moduleRequestDTO) {
        log.info("Creating module type: {}", moduleRequestDTO.getModuleName());

        if (moduleTypeRepo.findByModuleName(moduleRequestDTO.getModuleName()).isPresent()) {
            throw new DuplicateKeyException(
                    "Module name '" + moduleRequestDTO.getModuleName() + "' already exists");
        }

        ModuleType moduleType = new ModuleType();
        BeanUtils.copyProperties(moduleRequestDTO, moduleType);
        moduleType.setHasSessions(moduleRequestDTO.getHasSessions());

        if (Boolean.TRUE.equals(moduleRequestDTO.getHasSessions())) {
            validateSessions(moduleRequestDTO.getSessions());

            moduleRequestDTO.getSessions().forEach(s -> {
                ModuleSession session = new ModuleSession();
                session.setSessionName(s.getSessionName());
                session.setSessionOrder(s.getSessionOrder());
                moduleType.addSession(session);
            });
        } else {
            moduleType.setSessions(new ArrayList<>());
        }

        Subsidiary subsidiary = new Subsidiary();
        subsidiary.setId(moduleRequestDTO.getSubsidiaryId());
        moduleType.setSubsidiary(subsidiary);
        moduleType.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        ModuleType saved = moduleTypeRepo.save(moduleType);

        audit.log("MODULE_TYPE_CONFIGURATIONS", AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, String.format("Created module '%s' with %d sessions under subsidiary ID %s",
                saved.getModuleName(),
                saved.getSessions() != null ? saved.getSessions().size() : 0,
                moduleRequestDTO.getSubsidiaryId()));

        log.info("Module type '{}' created successfully", moduleRequestDTO.getModuleName());
    }

    @Override
    public Map<String, String> update(Long id, ModuleRequestDTO moduleRequestDTO) {

        ModuleType existing = moduleTypeRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));

        String oldName = existing.getModuleName();
        Boolean oldHasSessions = existing.getHasSessions();
        ReconType oldReconType = existing.getReconType();
        ModuleType.ProcessType oldProcessType = existing.getProcessType();

        BeanUtils.copyProperties(moduleRequestDTO, existing, "id", "createdBy", "createdAt", "updatedAt", "sessions");

        if (moduleRequestDTO.getSessions() != null) {

            if (Boolean.TRUE.equals(moduleRequestDTO.getHasSessions())) {

                validateSessions(moduleRequestDTO.getSessions());

                for (ModuleSessionRequestDTO dto : moduleRequestDTO.getSessions()) {

                    Optional<ModuleSession> sessionOpt = existing.getSessions().stream()
                            .filter(s -> s.getSessionName().equalsIgnoreCase(dto.getSessionName()))
                            .findFirst();

                    if (sessionOpt.isPresent()) {
                        ModuleSession s = sessionOpt.get();
                        s.setSessionOrder(dto.getSessionOrder());
                    } else {
                        ModuleSession newSession = new ModuleSession();
                        newSession.setSessionName(dto.getSessionName());
                        newSession.setSessionOrder(dto.getSessionOrder());
                        existing.addSession(newSession);
                    }
                }

            } else {
                existing.setHasSessions(false);
            }
        }

        existing.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());

        ModuleType saved = moduleTypeRepo.save(existing);

        Map<String, Object> changes = new LinkedHashMap<>();

        if (!Objects.equals(oldName, saved.getModuleName()))
            changes.put("moduleName", Map.of("from", oldName, "to", saved.getModuleName()));

        if (!Objects.equals(oldHasSessions, saved.getHasSessions()))
            changes.put("hasSessions", Map.of("from", oldHasSessions, "to", saved.getHasSessions()));

        if (!Objects.equals(oldReconType, saved.getReconType()))
            changes.put("reconType", Map.of("from", oldReconType, "to", saved.getReconType()));

        if (!Objects.equals(oldProcessType, saved.getProcessType()))
            changes.put("processType", Map.of("from", oldProcessType, "to", saved.getProcessType()));

        audit.log("MODULE_TYPE_CONFIGURATION", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, changes.isEmpty() ? null : changes, "Updated module configuration", saved.getUpdatedBy());

        return Map.of("message", "Module type updated successfully");
    }

    private void validateSessions(List<ModuleSessionRequestDTO> sessions) {
        if (sessions == null || sessions.size() < 2) {
            throw new ResourceValidationException(
                    "If module has sessions, at least 2 sessions are required");
        }
        if (sessions.size() > 3) {
            throw new ResourceValidationException(
                    "Maximum of 3 sessions allowed per module");
        }

        long distinctOrders = sessions.stream()
                .map(ModuleSessionRequestDTO::getSessionOrder)
                .distinct()
                .count();
        if (distinctOrders != sessions.size()) {
            throw new ResourceValidationException(
                    "Each session must have a unique session order");
        }

        long distinctNames = sessions.stream()
                .map(ModuleSessionRequestDTO::getSessionName)
                .map(String::toLowerCase)
                .distinct()
                .count();
        if (distinctNames != sessions.size()) {
            throw new ResourceValidationException(
                    "Each session must have a unique name");
        }

        List<Integer> orders = sessions.stream()
                .map(ModuleSessionRequestDTO::getSessionOrder)
                .sorted()
                .toList();
        for (int i = 0; i < orders.size(); i++) {
            if (orders.get(i) != i + 1) {
                throw new ResourceValidationException(
                        "Session orders must be sequential starting from 1. " +
                                "Expected: 1, 2, ... but got: " + orders);
            }
        }
    }

    @Override
    public Map<String, String> softDelete(Long id) {

        ModuleType m = moduleTypeRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));

        String oldStatus = String.valueOf(m.getStatus());
        m.setStatus(false);
        m.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        m.setDeletedBy(subsidiaryConfigImpl.getFullNameOrEmail());

        moduleTypeRepo.save(m);

        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("status", Map.of("from", oldStatus, "to", "false"));

        audit.log("MODULE_CONFIGURATION", AuditEventType.DELETE, AuditEventStatus.SUCCESS, changes, "Soft deleted module type: " + m.getModuleName(), m.getDeletedBy());

        return Map.of("message", "Module type deactivated successfully");
    }

    @Override
    public ModuleTypeResponseDTO findById(Long id) {
        ModuleType moduleType = moduleTypeRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
        return mapToDto(moduleType);
    }

    @Override
    public Page<ModuleTypeResponseDTO> findAll(int page, int size, String sortField, String sortDirection, List<Long> policyIds, ReconType reconType) {
        Sort sort = Sort.by(Sort.Direction.fromString(sortDirection), sortField);

        Pageable pageable = PageRequest.of(page, size, sort);
//        Page<ModuleType> pagedData = moduleTypeRepo.findAll(pageable);
        Page<ModuleType> pagedData = moduleTypeRepo.searchModulesByPolicies(policyIds, reconType, pageable);

        if (pagedData.isEmpty()) {
            throw new ResourceNotFoundException("No modules found");
        }

        return pagedData.map(this::mapToDto);
    }

    @Override
    public List<ModuleNameIdDTO> findAllWithPermission(String permission) {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof CustomAuthenticationToken token)) {
            return List.of();
        }

        boolean canViewAllModules = "MANAGEMENT_REPORTS".equalsIgnoreCase(permission)
                && token.getAuthorities().stream()
                .anyMatch(authority -> "MANAGEMENT_REPORTS".equalsIgnoreCase(authority.getAuthority()));

        List<ModuleType> moduleTypes;
        if (canViewAllModules) {
            moduleTypes = moduleTypeRepo.findAllByStatusTrueAndProcessType(ModuleType.ProcessType.RECONCILIATION);
        } else {
            List<Long> moduleIds = policyEnforcer.getModuleIdsWithPermission(token, permission);
            if (moduleIds.isEmpty()) {
                return List.of();
            }

            moduleTypes = moduleTypeRepo.findAllById(moduleIds).stream()
                    .filter(moduleType -> Boolean.TRUE.equals(moduleType.getStatus()))
                    .toList();
        }

        // Batch these instead of one DB round-trip per module (previously findAllWithPermission
        // did a fetchLatestSuccessRmgtByModule + lazy glReconMgts load per module in the loop below).
        List<Long> activeModuleIds = moduleTypes.stream().map(ModuleType::getId).toList();
        Map<Long, ReconMgt> latestReconMgtByModuleId = reconMgtService.fetchLatestSuccessRmgtByModules(activeModuleIds);

        List<Long> reconMgtIds = latestReconMgtByModuleId.values().stream().map(ReconMgt::getId).toList();
        Map<Long, List<GLReconMgt>> glReconMgtsByReconMgtId = reconMgtIds.isEmpty() ? Map.of()
                : glReconMgtRepo.findAllByReconMgtIdIn(reconMgtIds).stream()
                        .collect(Collectors.groupingBy(g -> g.getReconMgt().getId()));

        return moduleTypes.stream()
                .map(moduleType -> {
                    ReconMgt latestReconMgt = latestReconMgtByModuleId.get(moduleType.getId());
                    List<GLReconMgt> glReconMgts = latestReconMgt != null
                            ? glReconMgtsByReconMgtId.getOrDefault(latestReconMgt.getId(), List.of())
                            : List.of();
                    Map<Long, String> analyticsByGlId = glAnalyticsByGlId(glReconMgts);

                    List<GlNameIdDTO> gls = moduleType.getGlMaintenances() == null ? List.of() : moduleType.getGlMaintenances().stream()
                            .map(gl -> new GlNameIdDTO(gl.getId(), gl.getGlName(), gl.getGlNumber(),
                                    parseGlAnalytics(analyticsByGlId.get(gl.getId()), gl.getId())))
                            .toList();

                    return new ModuleNameIdDTO(
                            moduleType.getId(),
                            moduleType.getModuleName(),
                            moduleType.getSubsidiary() != null ? moduleType.getSubsidiary().getId() : null,
                            moduleType.getSubsidiary() != null ? moduleType.getSubsidiary().getSubsidiaryName() : null,
                            moduleType.getReconType(),
                            latestReconMgt != null ? latestReconMgt.getReconDate() : null,
                            gls,
                            summarizeGlAnalytics(gls)
                    );
                })
                // Latest recon date first
                .sorted(Comparator.comparing(ModuleNameIdDTO::latestSuccessfulReconDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private Map<Long, String> glAnalyticsByGlId(List<GLReconMgt> glReconMgts) {
        Map<Long, String> analyticsByGlId = new HashMap<>();
        for (GLReconMgt glReconMgt : glReconMgts) {
            if (glReconMgt.getGlMaintenance() == null) {
                continue;
            }
            analyticsByGlId.putIfAbsent(glReconMgt.getGlMaintenance().getId(), glReconMgt.getAnalytics());
        }
        return analyticsByGlId;
    }

    private Map<String, GlAnalyticsValueDTO> parseGlAnalytics(String rawAnalyticsJson, Long glId) {
        if (rawAnalyticsJson == null) {
            return Map.of();
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawAnalyticsJson);
        } catch (JsonProcessingException e) {
            log.warn("Failed to parse GL analytics for glId={}: {}", glId, e.getMessage());
            return Map.of();
        }

        Map<String, Long> countByStatus = new LinkedHashMap<>();
        Map<String, BigDecimal> amountByStatus = new LinkedHashMap<>();
        root.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            countByStatus.put(entry.getKey(), value.path("count").asLong(0));
            amountByStatus.put(entry.getKey(), value.path("amount").isMissingNode() ? BigDecimal.ZERO : value.path("amount").decimalValue());
        });

        return buildAnalyticsValues(countByStatus, amountByStatus);
    }

    private Map<String, GlAnalyticsValueDTO> summarizeGlAnalytics(List<GlNameIdDTO> gls) {
        Map<String, Long> countByStatus = new LinkedHashMap<>();
        Map<String, BigDecimal> amountByStatus = new LinkedHashMap<>();

        for (GlNameIdDTO gl : gls) {
            if (gl.analytics() == null) {
                continue;
            }
            gl.analytics().forEach((status, value) -> {
                countByStatus.merge(status, value.count(), Long::sum);
                amountByStatus.merge(status, value.amount(), BigDecimal::add);
            });
        }

        return buildAnalyticsValues(countByStatus, amountByStatus);
    }

    private Map<String, GlAnalyticsValueDTO> buildAnalyticsValues(Map<String, Long> countByStatus, Map<String, BigDecimal> amountByStatus) {
        long totalCount = countByStatus.getOrDefault("All", 0L);

        Map<String, GlAnalyticsValueDTO> result = new LinkedHashMap<>();
        countByStatus.forEach((status, count) -> {
            BigDecimal amount = amountByStatus.getOrDefault(status, BigDecimal.ZERO);
            result.put(status, new GlAnalyticsValueDTO(count, amount, percentage(count, totalCount)));
        });
        return result;
    }

    private static BigDecimal percentage(long part, long total) {
        if (total == 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(part).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    @Override
    public ModuleType findModuleTypeById(Long id) {
        return moduleTypeRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
    }


    public ModuleTypeResponseDTO mapToDto(ModuleType moduleType) {
        ModuleTypeResponseDTO dto = new ModuleTypeResponseDTO();

        dto.setId(moduleType.getId());
        dto.setModuleName(moduleType.getModuleName());
        dto.setStatus(moduleType.getStatus());
        dto.setIsThirdPartyCombinedFiles(moduleType.getIsThirdPartyCombinedFiles());
        dto.setIsCoreCombinedFiles(moduleType.getIsCoreCombinedFiles());
        dto.setHasManyToManyMatching(moduleType.getHasManyToManyMatching());
        dto.setHasManyToManyManualMatching(moduleType.getHasManyToManyManualMatching());
        dto.setGlNumberMatchWithStatementAccount(moduleType.getGlNumberMatchWithStatementAccount());
        dto.setAutoBalanceMatching(moduleType.getAutoBalanceMatching());
        dto.setAutoCleanDuplicates(moduleType.getAutoCleanDuplicates());
        dto.setScanCoreFiles(moduleType.getScanCoreFiles());
        dto.setVarianceCheck(moduleType.getHasVarianceCheck());
        dto.setHasSourceBalance(moduleType.getHasSourceBalance());
        dto.setHasDestBalance(moduleType.getHasDestBalance());
        dto.setHasBridgeFile(moduleType.getHasBridgeFile());
        dto.setOpenManualMatching(moduleType.getOpenManualMatching());
        dto.setSkipBalanceCarryForward(moduleType.getSkipBalanceCarryForward());
        dto.setAutoPosting(moduleType.getAutoPosting());
        dto.setPostingFile(moduleType.getPostingFile());
        dto.setByPassNormalMatching(moduleType.getByPassNormalMatching());
        dto.setProcessType(moduleType.getProcessType());
        dto.setReconType(moduleType.getReconType());
        dto.setHasSessions(moduleType.getHasSessions());
        dto.setVarianceCheck(moduleType.getHasVarianceCheck());
        dto.setAutoBalanceMatching(moduleType.getAutoBalanceMatching());
        dto.setAutoCleanDuplicates(moduleType.getAutoCleanDuplicates());
        dto.setPostVarianceCheck(moduleType.getPostVarianceCheck());
        dto.setCreditAmortizationEnabled(moduleType.getCreditAmortizationEnabled());
        dto.setAmortizeCredits(moduleType.getAmortizeCredits());

        if (moduleType.getSessions() != null) {
            dto.setSessions(
                    moduleType.getSessions()
                            .stream()
                            .sorted(Comparator.comparingInt(ModuleSession::getSessionOrder))
                            .map(s -> new ModuleSessionResponseDTO(s.getId(), s.getSessionName(), s.getSessionOrder()))
                            .toList()
            );
        }


        if (moduleType.getSubsidiary() != null) {
            dto.setSubsidiaryId(moduleType.getSubsidiary().getId());
            dto.setSubsidiaryName(moduleType.getSubsidiary().getSubsidiaryName());
        }

        if (moduleType.getGlMaintenances() != null) {
            List<ModuleResponse> glDtos = moduleType.getGlMaintenances().stream()
                    .map(gl -> {
                        ModuleResponse item = new ModuleResponse();
                        item.setId(gl.getId());
                        item.setGlName(gl.getGlName());
                        item.setGlNumber(gl.getGlNumber());
                        item.setStatementAccountNumber(gl.getStatementAccountNumber());
                        item.setStatus(gl.getStatus());
                        item.setTolerance(gl.getTolerance());
                        item.setAllowFileMiss(gl.getAllowFileMiss());
                        item.setApprovalStatus(gl.getApprovalStatus() != null ? gl.getApprovalStatus().name() : null);
                        if (gl.getCurrencies() != null) {
                            item.setCurrencyNames(gl.getCurrencies().stream()
                                    .map(co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency::getCurrencyName)
                                    .toList());
                        }
                        return item;
                    }).toList();
            dto.setGlMaintenances(glDtos);
        }

        return dto;
    }

    @Override
    public List<ModuleType> findAllByIds(Set<Long> ids) {
        return moduleTypeRepo.findAllById(ids);
    }

    @Override
    public List<ModuleSessionResponseDTO> getSessionsByGlMaintenance(Long glMaintenanceId) {
        GlMaintenance gl = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found"));
        ModuleType moduleType = gl.getModuleType();

        return moduleSessionRepository.findByModuleType_IdOrderBySessionNameAsc(moduleType.getId())
                .stream()
                .map(s -> new ModuleSessionResponseDTO(
                        s.getId(),
                        s.getSessionName(),
                        s.getSessionOrder()
                ))
                .toList();
    }

    @Override
    public List<ModuleSessionResponseDTO> getSessionsByModuleType(Long moduleTypeId) {
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Module type not found"));

        if (!Boolean.TRUE.equals(moduleType.getHasSessions())) {
            throw new ResourceValidationException(
                    "Module '" + moduleType.getModuleName() + "' does not support sessions");
        }

        return moduleSessionRepository.findByModuleType_IdOrderBySessionOrderAsc(moduleTypeId)
                .stream()
                .map(s -> new ModuleSessionResponseDTO(s.getId(), s.getSessionName(), s.getSessionOrder()))
                .toList();
    }

}
