package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionRecord {
    private Long id;
    private String rrn;
    private String solId;
    private String account;
    private String tranId;
    private String branch;

    private String tranDate;
    private String valueDate;
    private String processedDate;

    private String refNum;
    private String tranRemarks;
    private String tranParticular;
    private String getTranParticular2;

    private String tranType;
    private BigDecimal amount;
    private BigDecimal totalAmount;
    private BigDecimal exchangeRate;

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
    private String finResponseCode;
}
