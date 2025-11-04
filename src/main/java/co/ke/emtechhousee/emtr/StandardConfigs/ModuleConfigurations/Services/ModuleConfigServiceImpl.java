package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.ModuleRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;

import java.util.Map;

public class ModuleConfigServiceImpl implements ModuleConfigService {
    @Override
    public void create(ModuleRequestDTO moduleRequestDTO) throws DuplicateKeyException {

    }

    @Override
    public Map<String, String> update(Long id, ModuleRequestDTO moduleRequestDTO) throws ResourceNotFoundException {
        return Map.of();
    }

    @Override
    public Map<String, String> softDelete(Long id) throws ResourceNotFoundException {
        return Map.of();
    }

    @Override
    public ModuleType findById(Long id) throws ResourceNotFoundException {
        return null;
    }

    @Override
    public Page<ModuleType> findAll(int page, int size, String sortField, String sortDirection) throws ResourceNotFoundException {
        return null;
    }
}
