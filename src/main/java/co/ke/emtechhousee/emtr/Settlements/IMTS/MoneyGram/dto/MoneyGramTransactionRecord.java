package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
    public class MoneyGramTransactionRecord {
    private Date tranDate;
    private String tranId;
    private String tranRef;
    private String legacyid;
    private String branchName;
    private String branchCode;
    private String accountNumber;
    private String tranType;
    private BigDecimal baseAmount;
    private BigDecimal feeAmount;
    private BigDecimal commAmount;
    private BigDecimal totalAmount;

    /**
     * Derived at settlement time.
     * Carries the actual posting value used in the core banking settlement report:
     * <ul>
     *   <li>Receive (C) — positive credit (abs of file totalAmount)</li>
     *   <li>Excise Duty (C) — positive credit (abs of commAmount)</li>
     *   <li>Commission (C) — positive credit (abs of 20% × feeAmount)</li>
     *   <li>Modified Send (D) — negative debit (-(baseAmount + 40% × feeAmount))</li>
     * </ul>
     * Zero / null for raw activity records before settlement processing.
     */
    private BigDecimal postingAmount;

    /**
     * Derived at settlement time: narration string set by {@code MoneyGramSettlementEngine}.
     */
    private String remarks;
}
