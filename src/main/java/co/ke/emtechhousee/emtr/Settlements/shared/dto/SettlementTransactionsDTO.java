package co.ke.emtechhousee.emtr.Settlements.shared.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.Builder;

import java.math.BigDecimal;
import java.util.Date;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SettlementTransactionsDTO {

    private Long id;
    private String transactionType;
    private String glAccount;
    private String cardNumber;
    private String accountNumber;
    private Date settlementDate;
    private String referenceNumber;
    private String currency;
    private BigDecimal settlementAmount;
    private String subsidiary;
    private String partTranType;
    private String transParticular;
    private String terminalNumber;
    private String moduleName;
    private String glName;
    private Long moduleTypeId;
    private Long glMaintenanceId;
    private BigDecimal totalCredits;
    private BigDecimal totalDebits;
    private BigDecimal netSettlement;
    private Long totalCreditCount;
    private Long totalDebitCount;
}