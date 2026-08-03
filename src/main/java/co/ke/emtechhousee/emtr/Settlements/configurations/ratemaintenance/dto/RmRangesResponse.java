package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RmRangesResponse {

    private Long id;
    private BigDecimal lowerLimit;
    private BigDecimal upperLimit;
    private BigDecimal bankShare;
    private BigDecimal agentShare;
    private BigDecimal fixedShare;
}
