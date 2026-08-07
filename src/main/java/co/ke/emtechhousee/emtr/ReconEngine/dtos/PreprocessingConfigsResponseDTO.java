package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PreprocessingConfigsResponseDTO {
    private Long id;
    private String moduleTypeName;
    private String sourceType;
    private String columnName;
    private String operation;
    private BigDecimal operationValue;
    private Boolean active;
    private String description;
    private Boolean engageValueStreaming;
    private Boolean engageMultiPairerResolution;
    private Boolean isControlledGl;

}
