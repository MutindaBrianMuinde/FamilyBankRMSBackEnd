package co.ke.emtechhousee.emtr.Utils.Analytics;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VarianceBreakdownDTO {

    private String branch;
    private String currency;

    private BigDecimal sourceClosingBal;
    private BigDecimal destinationClosingBal;
    private BigDecimal netVariance;

}