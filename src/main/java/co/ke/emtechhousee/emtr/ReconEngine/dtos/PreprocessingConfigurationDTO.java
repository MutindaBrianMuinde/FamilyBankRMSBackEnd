package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.enums.AmountOperation;
import co.ke.emtechhousee.emtr.ReconEngine.models.PreprocessingConfigurations;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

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
        Boolean engageMultiPairerResolution,
        Boolean isControlledGl
) {
    @JsonCreator
    public static PreprocessingConfigurationDTO create(
            @JsonProperty("moduleTypeId") Long moduleTypeId,
            @JsonProperty("sourceType") String sourceType,
            @JsonProperty("columnName") String columnName,
            @JsonProperty("operation") String operation,
            @JsonProperty("operationValue") BigDecimal operationValue,
            @JsonProperty("active") Boolean active,
            @JsonProperty("description") String description,
            @JsonProperty("engageValueStreaming") Boolean engageValueStreaming,
            @JsonProperty("engageMultiPairerResolution") Boolean engageMultiPairerResolution,
            @JsonProperty("isControlledGl") Boolean isControlledGl
    ) {
        return new PreprocessingConfigurationDTO(
                moduleTypeId,
                (sourceType == null || sourceType.isBlank() || sourceType.trim().equalsIgnoreCase("null")) ? null : SourceType.valueOf(sourceType.trim().toUpperCase()),
                columnName,
                (operation == null || operation.isBlank() || operation.trim().equalsIgnoreCase("null")) ? null : AmountOperation.valueOf(operation.trim().toUpperCase()),
                operationValue,
                active,
                description,
                engageValueStreaming,
                engageMultiPairerResolution,
                isControlledGl
        );
    }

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
                entity.getEngageMultiPairerResolution(),
                entity.getIsControlledGl()
        );
    }
}