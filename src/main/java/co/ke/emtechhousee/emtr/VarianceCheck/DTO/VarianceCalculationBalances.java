package co.ke.emtechhousee.emtr.VarianceCheck.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VarianceCalculationBalances {
    private BigDecimal currentSourceClosingBal = BigDecimal.ZERO;

    private BigDecimal currentDestClosingBal = BigDecimal.ZERO;

    private BigDecimal prevSourceClosingBal = BigDecimal.ZERO;

    private BigDecimal prevDestClosingBal = BigDecimal.ZERO;
}
