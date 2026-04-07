package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Represents a single row from the MoneyGram IMT Daily Summary XLSX file.
 * A complete file contains exactly four records:
 *  1. Send
 *  2. Receive
 *  3. Net Total  (local currency – KES)
 *  4. Settlement (USD) – tranCount is null for this row
 */
@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class MoneyGamDailySummaryRecord {

    /** Settlement date shared by all four rows (from columns B / C). */
    private Date        tranDate;

    /** Row descriptor: "Send", "Receive", "Net Total", "Settlement" etc. (column D). */
    private String      tranType;

    /**
     * Number of transactions for this type (columns G / H).
     * Null for the Settlement (USD) row which carries no count.
     */
    private Integer     tranCount;

    /** Base transaction amount (columns I / J). */
    private BigDecimal  baseAmount;

    /** Fee amount (column K). */
    private BigDecimal  feeAmount;

    /** FX revenue share (column L). */
    private BigDecimal  fxRevShare;

    /** Commission amount (columns M / N). */
    private BigDecimal  commAmount;

    /** Adjustments (column O). */
    private BigDecimal  adjustments;

    /** Total amount (column Q). */
    private BigDecimal  totalAmount;
}
