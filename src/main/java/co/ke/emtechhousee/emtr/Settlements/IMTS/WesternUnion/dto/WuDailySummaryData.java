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

    /** Settlement date. */
    private LocalDate date;

    /** Σ |baseAmount| for all Pay (P) transactions. */
    private BigDecimal receiveSett;

    /** Σ (FXGain + COMM) = 90 % of each {@code totalCommission}. */
    private BigDecimal commsTotal;

    /** Σ 10 % of each {@code totalCommission} (Market Share lump). */
    private BigDecimal mktShare;

    /** Σ |taxAmount| for all Send (S) transactions. */
    private BigDecimal exciseDuty;

    /**
     * Σ -(|baseAmount| + |feeAmount| + |taxAmount|) for all Send (S) transactions.
     * Always negative.
     */
    private BigDecimal sendSett;

    /**
     * Σ (principleAmountLoc + chargesAmountLoc + fxAmountLoc) from the summary file.
     * Typically negative — represents the net LOC obligation.
     */
    private BigDecimal locTotal;
}
