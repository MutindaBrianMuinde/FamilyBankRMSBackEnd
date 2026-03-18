package co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.dto;

import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.enums.RateType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RatesConfigDTO {

    private Long id;

    @NotNull(message = "Percentage is required")
    @DecimalMin(value = "0.0", inclusive = true, message = "Percentage must be at least 0")
    @DecimalMax(value = "100.0", inclusive = true, message = "Percentage must not exceed 100")
    private BigDecimal percentage;

    @NotNull(message = "Rate type is required")
    private RateType rateType;

    @NotNull(message = "Module Type ID is required")
    private Long moduleTypeId;

    private String moduleTypeName;

    @NotNull(message = "Subsidiary ID is required")
    private Long subsidiaryId;

    private String subsidiaryName;

    private Boolean status;

    private String createdBy;
}