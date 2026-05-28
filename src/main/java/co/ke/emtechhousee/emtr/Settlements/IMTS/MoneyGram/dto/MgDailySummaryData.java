package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;


@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class MgDailySummaryData {
    private LocalDate date;
    private BigDecimal receiveSett;
    private BigDecimal exciseDuty;
    private BigDecimal commission;
    private BigDecimal sendSett;
    private BigDecimal locTotal;
    /** FX variance distributed to commission rows. Positive = gain added, negative = loss deducted. */
    private BigDecimal fxVariance;
    /** Variance recorded as a PENDING SETTLEMENT transaction (exceeds tolerance). */
    private BigDecimal pendingVariance;
}
