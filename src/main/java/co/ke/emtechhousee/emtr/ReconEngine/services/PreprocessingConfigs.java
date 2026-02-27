package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.AmountColumnDTO;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.PreprocessingConfigsResponseDTO;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.PreprocessingConfigurationDTO;
import co.ke.emtechhousee.emtr.ReconEngine.enums.AmountOperation;
import co.ke.emtechhousee.emtr.ReconEngine.models.PreprocessingConfigurations;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.PreprocessingConfigurationsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class PreprocessingConfigs {

    private final PreprocessingConfigurationsRepository repository;
    private final ModuleTypeRepo moduleTypeRepo;

    public PreprocessingConfigurationDTO create(PreprocessingConfigurationDTO dto) {
        validate(dto, null);

        ModuleType moduleType = moduleTypeRepo.findById(dto.moduleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("ModuleType not found"));

        PreprocessingConfigurations config = PreprocessingConfigurations.builder()
                .moduleType(moduleType)
                .sourceType(dto.sourceType())
                .columnName(dto.columnName().toLowerCase().trim())
                .operation(dto.operation())
                .operationValue(dto.operationValue())
                .active(dto.active() != null ? dto.active() : true)
                .description(dto.description())
                .engageValueStreaming(dto.engageValueStreaming() != null ? dto.engageValueStreaming() : false)
                .engageMultiPairerResolution(dto.engageMultiPairerResolution() != null ? dto.engageMultiPairerResolution() : false)
                .build();

        return PreprocessingConfigurationDTO.fromEntity(repository.save(config));
    }

    public PreprocessingConfigurationDTO update(Long id, PreprocessingConfigurationDTO dto) {
        PreprocessingConfigurations existing = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Preprocessing configuration not found"));

        validate(dto, id);

        ModuleType moduleType = moduleTypeRepo.findById(dto.moduleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("ModuleType not found"));

        existing.setModuleType(moduleType);
        existing.setSourceType(dto.sourceType());
        existing.setColumnName(dto.columnName().toLowerCase().trim());
        existing.setOperation(dto.operation());
        existing.setOperationValue(dto.operationValue());
        existing.setActive(dto.active() != null ? dto.active() : existing.getActive());
        existing.setDescription(dto.description());
        existing.setEngageValueStreaming(dto.engageValueStreaming() != null ? dto.engageValueStreaming() : existing.getEngageValueStreaming());
        existing.setEngageMultiPairerResolution(dto.engageMultiPairerResolution() != null ? dto.engageMultiPairerResolution() : existing.getEngageMultiPairerResolution());

        return PreprocessingConfigurationDTO.fromEntity(repository.save(existing));
    }

    public Optional<PreprocessingConfigsResponseDTO> getById(Long id) {
        try {
            Optional<PreprocessingConfigurations> configs = repository.findById(id);
            return configs.map(this::mapToDto);
        } catch (Exception e) {
            throw new ResourceNotFoundException("Preprocessing configuration not found.");
        }
    }

    public Page<PreprocessingConfigsResponseDTO> getByModuleType(Long moduleTypeId, Pageable pageable) {
        Page<PreprocessingConfigurations> configurations = repository.findByModuleType_Id(moduleTypeId, pageable);
        return configurations.map(this::mapToDto);
    }

    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Preprocessing configuration not found");
        }
        repository.deleteById(id);
    }

    public PreprocessingConfigurationDTO toggleActive(Long id) {
        PreprocessingConfigurations config = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Preprocessing configuration not found"));
        config.setActive(!config.getActive());
        return PreprocessingConfigurationDTO.fromEntity(repository.save(config));
    }

    private void validate(PreprocessingConfigurationDTO dto, Long existingId) {
        if (dto.moduleTypeId() == null) {
            throw new ResourceValidationException("ModuleType is required");
        }
        if (dto.sourceType() == null) {
            throw new ResourceValidationException("SourceType is required");
        }
        if (dto.columnName() == null || dto.columnName().isBlank()) {
            throw new ResourceValidationException("Column name is required");
        }
        if (dto.operation() == null) {
            throw new ResourceValidationException("Operation is required");
        }
        if (dto.operationValue() == null) {
            throw new ResourceValidationException("Operation value is required");
        }
        if (dto.operation() == AmountOperation.DIVIDE
                && dto.operationValue().compareTo(BigDecimal.ZERO) == 0) {
            throw new ResourceValidationException("Division by zero is not allowed. Please provide a non-zero operation value.");
        }


        boolean duplicateExists = existingId == null
                ? repository.existsByModuleType_IdAndSourceTypeAndColumnName(
                dto.moduleTypeId(), dto.sourceType(), dto.columnName().toLowerCase().trim())
                : repository.existsByModuleType_IdAndSourceTypeAndColumnNameAndIdNot(
                dto.moduleTypeId(), dto.sourceType(), dto.columnName().toLowerCase().trim(), existingId);

        if (duplicateExists) {
            throw new ResourceValidationException(
                    String.format("A configuration for column '%s' on %s already exists for this module.",
                            dto.columnName(), dto.sourceType()));
        }
    }

    public static final List<AmountColumnDTO> CONFIGURABLE_AMOUNT_COLUMNS = List.of(
            new AmountColumnDTO("tranAmount",       "Transaction Amount"),
            new AmountColumnDTO("feeAmount",        "Fee Amount"),
            new AmountColumnDTO("commissionAmount", "Commission Amount"),
            new AmountColumnDTO("fxAmount",         "FX Amount"),
            new AmountColumnDTO("totalAmount",      "Total Amount"),
            new AmountColumnDTO("columnA",          "Column A"),
            new AmountColumnDTO("columnB",          "Column B"),
            new AmountColumnDTO("columnC",          "Column C"),
            new AmountColumnDTO("columnD",          "Column D"),
            new AmountColumnDTO("columnE",          "Column E")
    );

    public List<AmountColumnDTO> getConfigurableAmountColumns() {
        return CONFIGURABLE_AMOUNT_COLUMNS;
    }

    public Page<PreprocessingConfigsResponseDTO> getAllPreprocessingConfigs(Pageable pageable) {
        Page<PreprocessingConfigurations> configs = repository.findAll(pageable);
        return configs.map(this::mapToDto);

    }

    private PreprocessingConfigsResponseDTO mapToDto(PreprocessingConfigurations configurations) {
        PreprocessingConfigsResponseDTO responseDTO = new PreprocessingConfigsResponseDTO();
        responseDTO.setId(configurations.getId());
        responseDTO.setModuleTypeName(configurations.getModuleType().getModuleName());
        responseDTO.setSourceType(String.valueOf(configurations.getSourceType()));
        responseDTO.setDescription(configurations.getDescription());
        responseDTO.setOperation(String.valueOf(configurations.getOperation()));
        responseDTO.setOperationValue(configurations.getOperationValue());
        responseDTO.setColumnName(configurations.getColumnName());
        responseDTO.setActive(configurations.getActive());
        responseDTO.setEngageValueStreaming(configurations.getEngageValueStreaming());
        responseDTO.setEngageMultiPairerResolution(configurations.getEngageMultiPairerResolution());
        responseDTO.setActive(configurations.getActive());
        return responseDTO;

    }
}