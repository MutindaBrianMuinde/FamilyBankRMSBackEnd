package co.ke.emtechhousee.emtr.Utils.Analytics;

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
public class TransactionDTO {
    private Long id;
    private String rrn;
    private String solId;
    private String customerAccount;
    private String tranId;
    private String branch;
    private Date tranDate;
    private Date valueDate;
    private BigDecimal commissionAmount;
    private BigDecimal fxAmount;
    private String agentCode;
    private String refNum;
    private String tranRemarks;
    private String tranParticular;
    private String tranParticular2;
    private String tranType;
    private BigDecimal tranAmount;
    private BigDecimal totalAmount;
    private BigDecimal feeAmount;
    private String refCurrency;
    private String accountCurrency;
    private String transactionCurrency;
    private BigDecimal rate;
    private String channel;
    private String invoiceId;
    private String consumerId;
    private String tranEventCode;
    private String paymentTrackingId;
    private String tranStatus;
    private String statementAccount;
    private String glAccount;
    private String phoneNumber;
    private String cardNumber;
    private Date reconDate;
    private Date matchDate;
    private Date processedDate;
    private String source;
    private String status;
    private Boolean isVerified;
    private String description;
    private String exceptionReason;

    // GL Maintenance info (instead of the full entity)
    private Long glMaintenanceId;
    private String glName;
    private String glNumber;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
    private Long ageInDays;

}