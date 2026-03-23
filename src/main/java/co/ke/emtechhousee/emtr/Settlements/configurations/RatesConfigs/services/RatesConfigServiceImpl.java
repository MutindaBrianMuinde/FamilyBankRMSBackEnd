package co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.services;

import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.dto.RatesConfigDTO;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.models.RatesConfig;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.repository.RatesConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class RatesConfigServiceImpl implements RatesConfigService {

    private final RatesConfigRepository repository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final SubsidiaryConfigRepo subsidiaryRepo;
    private final UserRepository userRepo;

    private String getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(u -> u.getFirstName() + " " + u.getLastName())
                .orElse(email);
    }

    @Override
    @Transactional
    public RatesConfigDTO createRatesConfig(RatesConfigDTO dto) {

        validatePercentage(dto.getPercentage());

        // DUPLICATE CHECK
        boolean exists = repository.existsByRateTypeAndModuleType_IdAndSubsidiary_Id(
                dto.getRateType(),
                dto.getModuleTypeId(),
                dto.getSubsidiaryId()
        );

        if (exists) {
            ModuleType module = moduleTypeRepo.findById(dto.getModuleTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException("ModuleType not found"));
            Subsidiary subsidiary = subsidiaryRepo.findById(dto.getSubsidiaryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Subsidiary not found"));
            throw new IllegalArgumentException(
                    "Rates configuration already exists for "
                            + dto.getRateType() +
                            " under module " + module.getModuleName() +
                            " and subsidiary " + subsidiary.getSubsidiaryName()
            );
        }

        RatesConfig entity = mapToEntity(dto, true, null);
        entity.setCreatedBy(getCurrentUser());
        entity.setStatus(true);

        return mapToDTO(repository.save(entity));
    }

    @Override
    @Transactional
    public RatesConfigDTO updateRatesConfig(Long id, RatesConfigDTO dto) {

        validatePercentage(dto.getPercentage());

        RatesConfig existing = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rates config not found"));

        existing = mapToEntity(dto, false, existing);
        existing.setUpdatedBy(getCurrentUser());

        return mapToDTO(repository.save(existing));
    }

    @Override
    public RatesConfigDTO getById(Long id) {
        return repository.findById(id)
                .map(this::mapToDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Rates config not found"));
    }

    @Override
    public Page<RatesConfigDTO> getAllPaginated(Pageable pageable) {
        return repository.findAll(pageable).map(this::mapToDTO);
    }

    @Override
    public Page<RatesConfigDTO> search(String keyword, Pageable pageable) {
        String safeKeyword = keyword == null ? "" : keyword.trim();
        return repository.search(safeKeyword, pageable).map(this::mapToDTO);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        RatesConfig entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rates config not found"));

        entity.setDeletedBy(getCurrentUser());
        repository.delete(entity);
    }

    /** ----- MAPPING METHODS ----- */

    private RatesConfigDTO mapToDTO(RatesConfig entity) {
        RatesConfigDTO dto = new RatesConfigDTO();
        dto.setId(entity.getId());
        dto.setPercentage(entity.getPercentage());
        dto.setRateType(entity.getRateType());
        dto.setModuleTypeId(entity.getModuleType().getId());
        dto.setModuleTypeName(entity.getModuleType().getModuleName());
        dto.setSubsidiaryId(entity.getSubsidiary().getId());
        dto.setSubsidiaryName(entity.getSubsidiary().getSubsidiaryName());
        dto.setStatus(entity.getStatus());
        dto.setCreatedBy(entity.getCreatedBy());
        return dto;
    }

    /**
     * Map DTO -> Entity
     * @param dto the input DTO
     * @param isNew true if creating new, false if updating
     * @param existing existing entity if updating
     * @return RatesConfig entity ready to save
     */
    private RatesConfig mapToEntity(RatesConfigDTO dto, boolean isNew, RatesConfig existing) {

        ModuleType module = moduleTypeRepo.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("ModuleType not found"));
        Subsidiary subsidiary = subsidiaryRepo.findById(dto.getSubsidiaryId())
                .orElseThrow(() -> new ResourceNotFoundException("Subsidiary not found"));

        RatesConfig entity = isNew ? new RatesConfig() : existing;

        entity.setPercentage(dto.getPercentage());
        entity.setRateType(dto.getRateType());
        entity.setModuleType(module);
        entity.setSubsidiary(subsidiary);

        return entity;
    }

    /**
     * rates percentage validation
     */
    private void validatePercentage(BigDecimal percentage) {
        if (percentage == null) {
            throw new IllegalArgumentException("Percentage cannot be null");
        }

        if (percentage.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Percentage cannot be negative");
        }

        if (percentage.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Percentage cannot exceed 100");
        }
    }
}