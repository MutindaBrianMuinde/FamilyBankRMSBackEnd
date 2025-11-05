package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.ModuleRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;

import java.util.Map;

public interface ModuleConfigService {
    void create(ModuleRequestDTO moduleRequestDTO) throws DuplicateKeyException;
    Map<String, String> update(Long id, ModuleRequestDTO moduleRequestDTO) throws ResourceNotFoundException;
    Map<String, String>  softDelete(Long id) throws ResourceNotFoundException;
    ModuleType findById(Long id) throws ResourceNotFoundException;
    Page<ModuleType> findAll(int page, int size, String sortField, String sortDirection) throws ResourceNotFoundException;

}
