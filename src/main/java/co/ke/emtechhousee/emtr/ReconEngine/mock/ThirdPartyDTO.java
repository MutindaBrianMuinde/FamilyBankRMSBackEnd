package co.ke.emtechhousee.emtr.ReconEngine.mock;

import lombok.Data;
import java.util.Date;

@Data
public class ThirdPartyDTO {
    private Long id;
    private String amount;
    private String balance;
    private String country;
    private String currency;
    private String direction;
    private String myStatus;
    private String originStatus;
    private String payeeFsp;
    private String payeeFullName;
    private String payeeIdentifier;
    private String payeeIdentifierType;
    private String payeeRef;
    private String payerFsp;
    private String payerFullName;
    private String payerIdentifier;
    private String payerIdentifierType;
    private String payerRef;
    private String pseudoKey;
    private Date reconDate;
    private String rrn;
    private String scenario;
    private Date settlementWindowDate;
    private String settlementWindowId;
    private Date stateUpdatedAt;
    private String switchRef;
    private String telcom;
    private Date transDate;
    private String transactionCategory;
    private Date transactionCompletedDate;
    private String transactionState;
    private String transactionStateReason;
}

