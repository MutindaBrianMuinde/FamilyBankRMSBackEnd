package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconTypeFileInfo {
    private int sheetIndex;
    private String delimiter;
    private int totalColumns;

    private String lineFilterIdentifier;
    private String lineFilterValue;
    private int skipHeaderLines;
    private int skipFooterLines;
    /**
     * single_with_type data with single column for amount and a column for trantype
     * dual means we have both debit and credit amounts column, the reader will extract accordingly
     * singed means we have a single column for amounts but they dont have a column for trantype hence we have -ve amounts for debits
     * */
    private String amountFormat; // "single_with_type", "dual", "signed"

    private int tranDateIdx;
    private String tranDateFormat;

    private int valueDateIdx;
    private String valueDateFormat;

    private int glAccountIdx;
    private int accountNumberIdx;
    private int tranTypeIdx;
    private int tranAmountIdx;
    private int debitAmountIdx;
    private int creditAmountIdx;
    private int tranIdIdx;
    private int tranParticularIdx;
    private int tranParticular2Idx;
    private int refNumIdx;
    private int tranRemarksIdx;
    private int rateIdx;
    private int solIdIdx;
    private int transactionCurrencyIdx;
    private int accountCurrencyIdx;
    private int refCurrencyIdx;

    private int channelIdx;
    private int invoiceIdIdx;
    private int consumerIdIdx;
    private int tranEventCodeIdx;
    private int paymentTrackingIdIdx;

    private int branchIdx;
    private int exchangeRateIdx;
    private int finResponseCodeIdx;
    private int tranStatusIdx;


}
