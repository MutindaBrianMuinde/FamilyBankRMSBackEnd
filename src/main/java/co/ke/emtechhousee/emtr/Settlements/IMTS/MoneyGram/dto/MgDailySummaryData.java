package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Holds the five categorised settlement totals for a single MoneyGram processed day.
 * Populated by {@code MgMonthlyReportService} from activity and summary inputs;
 * persisted to the monthly workbook summary sheet.
 *
 * <p>Sign convention:
 * <ul>
 *   <li>{@code receiveSett} — positive (credit, Σ |totalAmount| for C records)</li>
 *   <li>{@code exciseDuty}  — positive (credit, Σ |commAmount| for D records)</li>
 *   <li>{@code commission}  — positive (credit, Σ |SEND_COMMISSION_RATE × feeAmount| for D records)</li>
 *   <li>{@code sendSett}    — <em>negative</em> (debit, Σ -(|baseAmount + FEE_INCLUSION_RATE × fee|))</li>
 *   <li>{@code locTotal}    — as-is from Net Total row of summary file (typically negative)</li>
 * </ul>
 * Their sum equals zero when reconciliation passes.
 */
@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class MgDailySummaryData {

    /** Settlement date. */
    private LocalDate date;

    /** Σ |totalAmount| for all Receive (C) transactions. */
    private BigDecimal receiveSett;

    /** Σ |commAmount| for all Send (D) transactions (booked as Excise Duty). */
    private BigDecimal exciseDuty;

    /**
     * Σ |{@code SEND_COMMISSION_RATE} × feeAmount| for all Send (D) transactions.
     * Represents the 20 % commission portion of the send fee.
     */
    private BigDecimal commission;

    /**
     * Σ -(|baseAmount + SEND_FEE_INCLUSION_RATE × feeAmount|) for all Send (D) transactions.
     * Always negative — represents the net debit posted for each send.
     */
    private BigDecimal sendSett;

    /**
     * Net Total {@code totalAmount} from the MoneyGram daily summary file.
     * Typically negative — represents the net LOC settlement obligation.
     */
    private BigDecimal locTotal;
}
