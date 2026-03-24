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
    private BigDecimal fxAmount;
    private BigDecimal commAmount;
    private BigDecimal totalAmount;
}
