package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.AiReadQualitySummary;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconTypeFileInfo {
    private int sheetIndex;
    /** Zero-based sheet indexes for transaction data (Excel multi-sheet). Null/empty falls back to sheetIndex. */
    private List<Integer> dataSheetIndexes;
    /**
     * Sheet index used for balance extraction when balances reside on a different
     * sheet from transaction data. Null means use the same raw lines as data.
     */
    private Integer balanceSheetIndex;
    private int totalColumns;

    private List<LineFilterRuleInfo> lineFilters;

    private int skipLines;
    private String delimiter;
    /**
     * When true, {@link #delimiter} holds a regex pattern used to split lines instead of a
     * literal separator (the "regex" delimiter option; the pattern itself lives in customDelimiter).
     */
    private Boolean regexDelimiter;

    /**
     * Map of field name to ColumnConfig for flexible field extraction
     * This supports both index-based and position-based parsing
     */
    private Map<String, ColumnConfig> columnConfigs;
    /**
     * Parsing method determines how to extract field values:
     * - "column_based" or "index_based": Use column index after splitting by delimiter
     * - "position_based" or "fixed_width": Extract from specific character positions in the line
     */
    private String parsingMethod;
    
    /**
     * single_with_type data with single column for amount and a column for trantype
     * dual means we have both debit and credit amounts column, the reader will extract accordingly
     * signed means we have a single column for amounts but they dont have a column for trantype hence we have -ve amounts for debits
     * */
    private String amountFormat; // "single_with_type", "dual", "signed"

    /**
     * When true, every read of this file goes through the AI vision model using the
     * saved column order, bypassing the classic delimited/fixed-width parsers.
     */
    private Boolean alwaysUseAiRead;

    /**
     * Module-specific fixed rules appended verbatim to every AI read prompt for this file type.
     * Saved on the file-type config during AI mapping; null/blank means "no extra rules".
     */
    private String aiReadRules;

    /**
     * Outcome of the last AI read of this file: null when the file was not read by the AI path,
     * otherwise a summary stating whether the extraction could be fully verified. Written by
     * GfrAiReadService and copied into the preview response.
     */
    private AiReadQualitySummary aiReadQuality;

    // LEGACY: Keep these for backward compatibility, but prefer using columnConfigs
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
    
    // TrantypeFilter configuration for dynamic transaction type identification
    private String trantypeIdentifier; // amount_columns, column, contains, starts_with, ends_with, regex
    private String trantypeIdentifierValue;
    private String staticTranType;
    private String trantypeColName;
    private String debitIdentifier;
    private String creditIdentifier;
    // Array-based identifiers for multiple debit/credit identifier values
    private List<String> debitIdentifiers;
    private List<String> creditIdentifiers;
    // Negative amount handling
    private Boolean hasNegativeAmounts;
    private String negativeAmountHandling;
    // Unmatched transaction type fallback
    private String unmatchedTranType;
    // Per-side identification methods
    private String debitIdentifierMethod;
    private String creditIdentifierMethod;
    
    /**
     * Reference pipeline for RRN extraction.
     * Contains ordered rules for extracting reference numbers from transaction data.
     */
    private ReferencePipeline referencePipeline;
    
    /**
     * Balance configuration for extracting opening and closing balances.
     * Contains rules for extracting balances from transaction files.
     */
    private BalanceConfig balanceConfig;

    // Amount Computation: adjustments to apply to the raw amount after extraction
    private Boolean amountComputationEnabled;
    private java.util.List<ProductsConfig.AmountAdjustmentConfig> amountAdjustments;
    
    /**
     * File-level value bindings: extract a value once from a specific row/column of the raw file
     * and stamp it onto every TransactionRecord produced from that file.
     */
    private java.util.List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo> fileValueBindings;

    /**
     * Raw file lines captured during preview operations.
     * Used for balance extraction and other operations that need raw file data.
     */
    private java.util.List<String> rawFileLines;

    /**
     * Raw lines read from the dedicated balance sheet (Excel multi-sheet only).
     * Populated when {@code balanceConfig.balanceSheetIndex} is set.
     * BalanceBuilderService uses these instead of {@code rawFileLines} when present.
     */
    private java.util.List<String> balanceSheetRawLines;

    /**
     * Raw XML elements captured during preview operations (for XML files).
     * Used for XML balance extraction.
     */
    private java.util.List<org.w3c.dom.Element> xmlElements;
    
    // XML parsing configuration
    private String recordPath;  // e.g., "Document.BkToCstmrStmt.Stmt.Ntry"
    private String namespace;
    private Boolean useNamespace;
    
    /**
     * Helper method to check if position-based parsing is enabled
     */
    public boolean isPositionBasedParsing() {
        return "fixed_width".equalsIgnoreCase(parsingMethod);
    }
    
    /**
     * Helper method to check if column-based (index) parsing is enabled.
     * "pdf" counts as column-based: PDF text extraction produces lines that are
     * then split on the configured delimiter.
     */
    public boolean isColumnBasedParsing() {
        return "delimited".equalsIgnoreCase(parsingMethod) || "pdf".equalsIgnoreCase(parsingMethod);
    }
    
    /**
     * Helper method to check if XML parsing is enabled
     */
    public boolean isXmlParsing() {
        return "xml".equalsIgnoreCase(parsingMethod);
    }


}
