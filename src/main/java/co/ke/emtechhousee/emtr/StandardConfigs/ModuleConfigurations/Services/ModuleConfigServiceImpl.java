package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.ModuleResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.*;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class ModuleConfigServiceImpl implements ModuleConfigService {
    private final ModuleTypeRepo moduleTypeRepo;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;

    public void create(ModuleRequestDTO moduleRequestDTO) {

        log.info("Creating module type: {}", moduleRequestDTO.getModuleName());

        if (moduleTypeRepo.findByModuleName(moduleRequestDTO.getModuleName()).isPresent()) {
            throw new DuplicateKeyException(
                    "Module name '" + moduleRequestDTO.getModuleName() + "' already exists"
            );
        }

        ModuleType moduleType = new ModuleType();
        BeanUtils.copyProperties(moduleRequestDTO, moduleType);

        Subsidiary subsidiary = new Subsidiary();
        subsidiary.setId(moduleRequestDTO.getSubsidiaryId());
        moduleType.setSubsidiary(subsidiary);

        moduleType.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());

        moduleTypeRepo.save(moduleType);

        log.info("Module type '{}' created successfully", moduleRequestDTO.getModuleName());
    }

    @Override
    public Map<String, String> update(Long id, ModuleRequestDTO moduleRequestDTO) throws ResourceNotFoundException {
        ModuleType m = moduleTypeRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
        BeanUtils.copyProperties(moduleRequestDTO, m, "id", "createdBy", "createdAt", "updatedAt");
        m.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        moduleTypeRepo.save(m);
        return Map.of("message", "Module type updated successfully");
    }

    @Override
    public Map<String, String> softDelete(Long id) throws ResourceNotFoundException {
        ModuleType m = moduleTypeRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
        m.setStatus(false);
        m.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        m.setDeletedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        moduleTypeRepo.save(m);
        return Map.of("message", "Module type deactivated successfully");
    }


    @Override
    public ModuleTypeResponseDTO findById(Long id) {
        ModuleType moduleType = moduleTypeRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
        return mapToDto(moduleType);
    }

    @Override
    public Page<ModuleTypeResponseDTO> findAll(int page, int size, String sortField, String sortDirection,List<Long> policyIds) {
        Sort sort = Sort.by(Sort.Direction.fromString(sortDirection), sortField);

        Pageable pageable = PageRequest.of(page, size, sort);
//        Page<ModuleType> pagedData = moduleTypeRepo.findAll(pageable);
        Page<ModuleType> pagedData=moduleTypeRepo.searchModulesByPolicies(policyIds,pageable);

        if (pagedData.isEmpty()) {
            throw new ResourceNotFoundException("No modules found");
        }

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
        dto.setGlNumberMatchWithStatementAccount(moduleType.getGlNumberMatchWithStatementAccount());
        dto.setVarianceCheck(moduleType.getVarianceCheck());
        dto.setHasSourceBalance(moduleType.getHasSourceBalance());
        dto.setHasDestBalance(moduleType.getHasDestBalance());
        dto.setAutoPosting(moduleType.getAutoPosting());
        dto.setPostingFile(moduleType.getPostingFile());
        dto.setProcessType(moduleType.getProcessType());
        dto.setReconType(moduleType.getReconType());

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
                        if (gl.getCurrency() != null) {
                            item.setCurrencyName(gl.getCurrency().getCurrencyName());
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


}
