package co.ke.emtechhousee.emtr.FloatRecon.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * One row produced by FloatThirdPartyFileReader — the last Float Account
 * transaction per distinct STORE_SHORT_CODE in the M-Pesa CSV.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ThirdPartyFileRow {

    /** STORE_SHORT_CODE from the M-Pesa file */
    private String storeShortCode;

    /** START_TIMESTAMP of the last transaction for this store */
    private String startTimestamp;

    /** ACCOUNT_TYPE_NAME (always "Float Account" for rows kept by the reader) */
    private String accountTypeName;

    /** RECEIPT_NUMBER of the last transaction */
    private String receiptNumber;

    /** END_TIMESTAMP of the last transaction */
    private String endTimestamp;

    /** TRANSACTION_PARTY_DETAILS */
    private String transactionPartyDetails;

    /** CREDIT_AMOUNT of the last transaction */
    private BigDecimal creditAmount;

    /** DEBIT_AMOUNT of the last transaction */
    private BigDecimal debitAmount;

    /**
     * BALANCE after the last transaction — this is the M-Pesa float balance
     * used for reconciliation.
     */
    private BigDecimal balance;
}
