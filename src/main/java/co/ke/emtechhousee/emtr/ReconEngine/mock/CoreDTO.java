package co.ke.emtechhousee.emtr.ReconEngine.mock;

import lombok.Data;
import java.util.Date;

@Data
public class CoreDTO {
    private Long id;
    private String accountName;
    private Double amount;
    private String bankId;
    private String branchDesc;
    private String country;
    private Double creditAmount;
    private String currency;
    private String customerAccount;
    private Double debitAmount;
    private String destinationAccount;
    private String fileStatus;
    private String foracid;
    private String glSubhead;
    private String origin;
    private String partTranSrlNum;
    private String partTranType;
    private String phoneNumber;
    private Date postedOn;
    private Date reconDate;
    private String refNum;
    private String reversalType;
    private String rrn;
    private String solId;
    private String telcom;
    private String tranId;
    private String tranParticular;
    private String tranParticular2;
    private String tranRemarks;
    private String tranRemarks2;
    private String tranSubType;
    private Date transDate;
    private Date valueDate;
}
