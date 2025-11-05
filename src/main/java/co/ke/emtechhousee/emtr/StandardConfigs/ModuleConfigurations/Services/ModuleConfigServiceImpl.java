package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.ModuleRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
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

import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ModuleConfigServiceImpl implements ModuleConfigService {
    private final ModuleTypeRepo moduleTypeRepo;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;

    @Override
    public void create(ModuleRequestDTO moduleRequestDTO) throws DuplicateKeyException {
        if (moduleTypeRepo.findByModuleName(moduleRequestDTO.getModuleName()).isPresent()) {
            throw new DuplicateKeyException(
                    "Module name '" + moduleRequestDTO.getModuleName() + "' already exists"            );
        }

        ModuleType moduleType = new ModuleType();
        BeanUtils.copyProperties(moduleRequestDTO, moduleType);
        moduleType.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        moduleTypeRepo.save(moduleType);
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
    public ModuleType findById(Long id) throws ResourceNotFoundException {
        return moduleTypeRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
    }

    @Override
    public Page<ModuleType> findAll(int page, int size, String sortField, String sortDirection) throws ResourceNotFoundException {
        Sort sort = Sort.by(
                Sort.Direction.fromString(sortDirection),
                sortField
        );

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<ModuleType> pagedData = moduleTypeRepo.findAll(pageable);

        if (pagedData.isEmpty()) {
            throw new ResourceNotFoundException("No modules found");
        }

        return pagedData;
    }

}
