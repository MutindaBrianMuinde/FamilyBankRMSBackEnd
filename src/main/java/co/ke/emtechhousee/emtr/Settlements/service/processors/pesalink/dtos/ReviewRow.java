package co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos;


import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;
import java.util.Date;

@Data
@Builder
public class ReviewRow {
    private String transactionType;
    private String glAccount;
    private String cardNumber;
    private Date settlementDate;
    private String referenceNumber;
    private BigDecimal settlementAmount;
    private String subsidiary;
    private String currency;
    private Date valueDate;
    private String partTranType;
    private String transParticular;
    private String terminalNumber;
    private Long glMaintenanceId;
    private Long moduleTypeId;
    private Long sessionId;
    private String sourceCode;
    private String batchNo;
    private String branchCode;
    private int currNo;
    private String uploadStat;
    private String finCycle;
    private String periodCode;
    private String ccyCd;
    private String initiationDate;
    private BigDecimal amount;
    private BigDecimal lcyEquivalent;
    private BigDecimal exchRate;
    private String account;
    private String accountBranch;
    private String txnCode;
    private String drCr;
    private String addlText;
    private String instrumentNo;
}