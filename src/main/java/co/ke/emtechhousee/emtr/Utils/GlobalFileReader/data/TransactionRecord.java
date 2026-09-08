package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class TransactionRecord {

    private Long id;
    private String rrn;
    private String solId;
    private String customerAccount;
    private String accountNumber;
    private String glAccount;
    private String statementAccount;
    private String tranId;
    private String branch;           // legacy field; use branchCode for new configurations
    private String branchCode;
    private String phoneNumber;
    private String cardNumber;
    private String agentCode;
    private String finResponseCode;
    private String description;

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
    private BigDecimal feeAmount;
    private BigDecimal commissionAmount;
    private BigDecimal fxAmount;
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

    private BigDecimal openingBalance;
    private BigDecimal closingBalance;
    private String senderAccount;
    private String receiverAccount;

    private BigDecimal columnA;
    private BigDecimal columnB;
    private BigDecimal columnC;
    private BigDecimal columnD;
    private BigDecimal columnE;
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
    private String columnY;
    private String columnZ;

    /**
     * The original raw line from the source file that produced this transaction.
     * Set during file parsing so transaction filters can access the correct raw columns
     * using zero-based columnIndex without misalignment caused by line-filter skipping.
     * Not persisted — used only at runtime for CALCULATED balance transaction filtering and dynamic global value bindings
     */
    @JsonIgnore
    private String rawLine;

    @JsonIgnore
    private String sourceSheet;

    /**
     * Value extracted from this row's configured comparison column, used to match this
     * record against its corresponding row in the other file (main file <-> bridge file)
     * for "Extract from Bridge" column mappings. Not persisted.
     */
    @JsonIgnore
    private String bridgeJoinKeyValue;

    /**
     * For bridge-file rows only: colName -> value extracted at that column's configured
     * bridgeColumnIndex, ready to be backfilled onto the matching main-file record. Not persisted.
     */
    @JsonIgnore
    private java.util.Map<String, String> bridgeValuesByColumn;

}
