package co.ke.emtechhousee.emtr.VarianceCheck.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VarianceCalculationDTO {
    private Long id;

    private LocalDate reconDate;

    private String glName;

    private String glNumber;

    private String statementAccountNumber;

    private String currency;

    private BigDecimal prevSourceClosingBal;

    private BigDecimal prevDestinationClosingBal;

    private BigDecimal currentSourceClosingBal;

    private BigDecimal currentDestinationClosingBal;

    private BigDecimal currentSourceDebits;

    private BigDecimal currentSourceCredits;

    private BigDecimal currentDestinationDebits;

    private BigDecimal currentDestinationCredits;

    private BigDecimal sourceDebitsCarriedForward;

    private BigDecimal sourceCreditsCarriedForward;

    private BigDecimal destinationDebitsCarriedForward;

    private BigDecimal destinationCreditsCarriedForward;

    private BigDecimal sourceVariance;

    private BigDecimal destinationVariance;

    private BigDecimal netComputedVariance;

    //For Nostros only
    private boolean hasMTs = false;
}
