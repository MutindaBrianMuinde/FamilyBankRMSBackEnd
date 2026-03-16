package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionRecord {

    private Long id;
    private String rrn;
    private String solId;
    private String customerAccount; //TODO check from ReconFile INFO mapping
    private String accountNumber; //TODO check from ReconFile INFO mapping
    private String glAccount;    //TODO add this to the mapping config and ReconfileInfo Mapping
    private String statementAccount; //TODO add this to the mapping config and ReconfileInfo Mapping
    private String tranId;
    private String branch;
    private String phoneNumber; //TODO add this to the mapping config and ReconfileInfo Mapping
    private String cardNumber; //TODO add this to the mapping config and ReconfileInfo Mapping
    private String agentCode; //TODO add this to the mapping config and ReconfileInfo Mapping

    private String tranDate;
    private String valueDate;
    private String processedDate;

    private String refNum;
    private String tranRemarks;
    private String tranParticular;
    private String tranParticular2;
    private String tranType;

    private BigDecimal tranAmount;
    private BigDecimal totalAmount;
    private BigDecimal feeAmount;//TODO add this to the mapping config and ReconfileInfo Mapping
    private BigDecimal commissionAmount;//TODO add this to the mapping config and ReconfileInfo Mapping
    private BigDecimal fxAmount; //TODO add this to the mapping config and ReconfileInfo Mapping
    private BigDecimal rate;

    private String refCurrency;
    private String accountCurrency;
    private String transactionCurrency;

    private String channel;
    private String invoiceId;
    private String consumerId;
    private String tranEventCode;
    private String paymentTrackingId;

    private String tranStatus;
    private String fileType;

    private String serialNumber;
    private BigDecimal runningBal;

    private BigDecimal columnA; //TODO add this to the mapping config and ReconfileInfo Mapping
    private BigDecimal columnB;//TODO add this to the mapping config and ReconfileInfo Mapping
    private BigDecimal columnC; //TODO add this to the mapping config and ReconfileInfo Mapping
    private BigDecimal columnD; //TODO add this to the mapping config and ReconfileInfo Mapping
    private BigDecimal columnE; //TODO add this to the mapping config and ReconfileInfo Mapping
    private String columnF;
    private String columnG;
    private String columnH;
    private String columnI;
    private String columnJ;
    private String columnK;
    private String columnL;
    private String columnM;
    private String columnN;
    private LocalDateTime columnO;
    private LocalDateTime columnP;
    private LocalDateTime columnQ;
    private LocalDateTime columnR;
    private Boolean columnS;
    private Boolean columnT;
    private Long columnU;
    private Integer columnV;
    private String columnW;
    private String columnX;
    private String columnY; //TODO add this to the mapping config and ReconfileInfo Mapping
    private String columnZ; //TODO add this to the mapping config and ReconfileInfo Mapping

    /**
     * The original raw line from the source file that produced this transaction.
     * Set during file parsing so transaction filters can access the correct raw columns
     * using zero-based columnIndex without misalignment caused by line-filter skipping.
     * Not persisted — used only at runtime for CALCULATED balance transaction filtering.
     */
    private String rawLine;

}
