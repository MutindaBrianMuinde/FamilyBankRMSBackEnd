package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.enums.AmountOperation;
import co.ke.emtechhousee.emtr.ReconEngine.models.PreprocessingConfigurations;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;

import java.math.BigDecimal;

public record PreprocessingConfigurationDTO(
        Long moduleTypeId,
        SourceType sourceType,
        String columnName,
        AmountOperation operation,
        BigDecimal operationValue,
        Boolean active,
        String description,
        Boolean engageValueStreaming,
        Boolean engageMultiPairerResolution
) {
    public static PreprocessingConfigurationDTO fromEntity(PreprocessingConfigurations entity) {
        return new PreprocessingConfigurationDTO(
                entity.getModuleType().getId(),
                entity.getSourceType(),
                entity.getColumnName(),
                entity.getOperation(),
                entity.getOperationValue(),
                entity.getActive(),
                entity.getDescription(),
                entity.getEngageValueStreaming(),
                entity.getEngageMultiPairerResolution()
        );
    }
}
