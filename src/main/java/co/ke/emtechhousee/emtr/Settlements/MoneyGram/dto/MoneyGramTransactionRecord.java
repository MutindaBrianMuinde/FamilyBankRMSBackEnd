package co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto;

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
     * Derived at settlement time: "REF: {tranRef}  dd.MM.yyyy"
     * Populated by {@code IMTSettlementEngine}, not by the file reader.
     */
    private String remarks;
}
