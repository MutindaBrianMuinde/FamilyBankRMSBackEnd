package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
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
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ModuleConfigServiceImpl implements ModuleConfigService {
    private final ModuleTypeRepo moduleTypeRepo;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final ModuleSessionRepository moduleSessionRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final AuditEventService auditEvent;

    public void create(ModuleRequestDTO moduleRequestDTO) {
        log.info("Creating module type: {}", moduleRequestDTO.getModuleName());

        if (moduleTypeRepo.findByModuleName(moduleRequestDTO.getModuleName()).isPresent()) {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "MODULE_CREATION",
                    String.format("Module creation failed: name '%s' already exists", moduleRequestDTO.getModuleName()),
                    "Module", null, moduleRequestDTO.getModuleName(), (Map<String,Object>) null);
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

        // CREATE: full entity snapshot in metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "MODULE_CREATED",
                String.format("Module '%s' created", saved.getModuleName()),
                "Module", "module_" + saved.getId(), saved.getModuleName(), Map.of(
                        "moduleId", saved.getId(),
                        "moduleName", saved.getModuleName(),
                        "reconType", saved.getReconType() != null ? saved.getReconType().name() : "",
                        "processType", saved.getProcessType() != null ? saved.getProcessType().name() : "",
                        "hasSessions", saved.getHasSessions(),
                        "sessionCount", saved.getSessions() != null ? saved.getSessions().size() : 0,
                        "subsidiaryId", moduleRequestDTO.getSubsidiaryId(),
                        "status", saved.getStatus(),
                        "createdBy", saved.getCreatedBy() != null ? saved.getCreatedBy() : ""
                ));

        log.info("Module type '{}' created successfully", moduleRequestDTO.getModuleName());
    }

    @Override
    public Map<String, String> update(Long id, ModuleRequestDTO moduleRequestDTO) {

        ModuleType existing = moduleTypeRepo.findById(id).orElseThrow(() -> {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "MODULE_UPDATE",
                    String.format("Module update failed: module with id %s not found", id),
                    "Module", "module_" + id, null, (Map<String,Object>) null);
            return new ResourceNotFoundException("Module type not found");
        });

        // Capture BEFORE state
        ModuleType before = new ModuleType();
        before.setId(existing.getId());
        before.setModuleName(existing.getModuleName());
        before.setHasSessions(existing.getHasSessions());
        before.setReconType(existing.getReconType());
        before.setProcessType(existing.getProcessType());
        before.setStatus(existing.getStatus());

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

        // Capture AFTER state
        ModuleType after = new ModuleType();
        after.setId(saved.getId());
        after.setModuleName(saved.getModuleName());
        after.setHasSessions(saved.getHasSessions());
        after.setReconType(saved.getReconType());
        after.setProcessType(saved.getProcessType());
        after.setStatus(saved.getStatus());

        // UPDATE: before/after overload
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "MODULE_MODIFIED",
                String.format("Module '%s' updated", saved.getModuleName()),
                "Module", "module_" + saved.getId(), saved.getModuleName(),
                before, after, (Map<String,Object>) null);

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

        ModuleType m = moduleTypeRepo.findById(id).orElseThrow(() -> {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "MODULE_DELETION",
                    String.format("Module deletion failed: module with id %s not found", id),
                    "Module", "module_" + id, null, (Map<String,Object>) null);
            return new ResourceNotFoundException("Module type not found");
        });

        // DELETE: capture full state before deletion for rollback
        Map<String, Object> deletedState = new HashMap<>();
        deletedState.put("moduleId", m.getId());
        deletedState.put("moduleName", m.getModuleName());
        deletedState.put("reconType", m.getReconType() != null ? m.getReconType().name() : "");
        deletedState.put("processType", m.getProcessType() != null ? m.getProcessType().name() : "");
        deletedState.put("hasSessions", m.getHasSessions());
        deletedState.put("statusBeforeDelete", m.getStatus());

        String moduleName = m.getModuleName();
        m.setStatus(false);
        m.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        m.setDeletedBy(subsidiaryConfigImpl.getFullNameOrEmail());

        moduleTypeRepo.save(m);

        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "MODULE_DELETED",
                String.format("Module '%s' deleted (soft)", moduleName),
                "Module", "module_" + id, moduleName, deletedState);

        return Map.of("message", "Module type deactivated successfully");
    }

    @Override
    public ModuleTypeResponseDTO findById(Long id) {
        ModuleType moduleType = moduleTypeRepo.findById(id).orElseThrow(() -> {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "MODULE_VIEW",
                    String.format("Module view failed: module with id %s not found", id),
                    "Module", "module_" + id, null, (Map<String,Object>) null);
            return new ResourceNotFoundException("Module type not found");
        });
        
        // VIEW (single): null metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "MODULE_VIEWED",
                String.format("Module '%s' viewed", moduleType.getModuleName()),
                "Module", "module_" + id, moduleType.getModuleName(), (Map<String,Object>) null);
        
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

        // VIEW (list): null resourceId and metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "MODULE_VIEWED",
                String.format("Modules list viewed: %d records", pagedData.getTotalElements()),
                "Module", null, null, (Map<String,Object>) null);

        return pagedData.map(this::mapToDto);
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
        dto.setVarianceCheck(moduleType.getHasVarianceCheck());
        dto.setHasSourceBalance(moduleType.getHasSourceBalance());
        dto.setHasDestBalance(moduleType.getHasDestBalance());
        dto.setHasBridgeFile(moduleType.getHasBridgeFile());
        dto.setOpenManualMatching(moduleType.getOpenManualMatching());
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
