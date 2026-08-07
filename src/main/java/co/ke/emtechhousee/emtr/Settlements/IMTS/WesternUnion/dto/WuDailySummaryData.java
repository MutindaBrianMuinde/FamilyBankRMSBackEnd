package co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Holds the six categorised settlement totals for a single processed day.
 * Populated by {@code WuMonthlyReportService} from the raw activity, commission
 * and summary inputs; persisted to the monthly workbook summary sheet.
 *
 * <p>Sign convention:
 * <ul>
 *   <li>{@code receiveSett} — positive (credit)</li>
 *   <li>{@code commsTotal}  — positive (credit, 90 % of commissions)</li>
 *   <li>{@code mktShare}    — positive (credit, 10 % of commissions)</li>
 *   <li>{@code exciseDuty}  — positive (credit)</li>
 *   <li>{@code sendSett}    — <em>negative</em> (debit)</li>
 *   <li>{@code locTotal}    — as-is from the summary file (typically negative)</li>
 * </ul>
 * Their sum therefore equals zero when reconciliation passes.
 */
@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class WuDailySummaryData {

    private LocalDate date;
    private BigDecimal receiveSett;
    private BigDecimal commsTotal;
    private BigDecimal mktShare;
    private BigDecimal exciseDuty;
    private BigDecimal sendSett;
    private BigDecimal locTotal;
    /** FX variance applied to market share row. Positive = gain added, negative = loss deducted. */
    private BigDecimal fxVariance;
    /** Variance recorded as a PENDING SETTLEMENT transaction (exceeds tolerance). */
    private BigDecimal pendingVariance;
}
