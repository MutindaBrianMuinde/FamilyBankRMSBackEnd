package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RmRangesRequest {

    @NotNull(message = "Lower limit is required")
    @DecimalMin(value = "0.0", message = "Lower limit must be greater than or equal to 0")
    private BigDecimal lowerLimit;

    @NotNull(message = "Upper limit is required")
    @DecimalMin(value = "0.0", message = "Upper limit must be greater than or equal to 0")
    private BigDecimal upperLimit;

    // For percentage type
    @DecimalMin(value = "0.0", message = "Bank share must be greater than or equal to 0")
    private BigDecimal bankShare;

    @DecimalMin(value = "0.0", message = "Agent share must be greater than or equal to 0")
    private BigDecimal agentShare;

    // For fixed value type
    @DecimalMin(value = "0.0", message = "Fixed share must be greater than or equal to 0")
    private BigDecimal fixedShare;
}
