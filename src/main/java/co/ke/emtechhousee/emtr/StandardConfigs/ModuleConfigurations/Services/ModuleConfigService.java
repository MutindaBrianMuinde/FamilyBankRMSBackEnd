package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.*;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.validation.constraints.NotNull;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface ModuleConfigService {
    void create(ModuleRequestDTO moduleRequestDTO) throws DuplicateKeyException;
    Map<String, String> update(Long id, ModuleRequestDTO moduleRequestDTO) throws ResourceNotFoundException;
    Map<String, String>  softDelete(Long id) throws ResourceNotFoundException;
    ModuleTypeResponseDTO findById(Long id) throws ResourceNotFoundException;
    Page<ModuleTypeResponseDTO> findAll(int page, int size, String sortField, String sortDirection, List<Long> policyId, ReconType reconType) throws ResourceNotFoundException;
    ModuleType findModuleTypeById(Long id) ;
    ModuleTypeResponseDTO mapToDto(ModuleType moduleType);
    List<ModuleSessionResponseDTO> getSessionsByModuleType(Long id);

    List<ModuleType> findAllByIds(@NotNull(message = "Module Id cannot be null") Set<Long> longs);

    List<ModuleSessionResponseDTO> getSessionsByGlMaintenance(Long glMaintenanceId);

    List<ModuleNameIdDTO> findAllWithPermission(String permission);
}
