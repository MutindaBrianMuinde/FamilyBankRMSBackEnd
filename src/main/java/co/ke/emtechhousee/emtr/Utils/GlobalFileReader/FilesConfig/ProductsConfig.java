package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;


import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProductsConfig {

    //this one defined the recon-type eg paypal or moneygram or airtime etc
    private Map<Long, Map<Long, RecontypeConfig>> products;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RecontypeConfig {
        private List<FileTypeConfig> fileTypes; //this describes the file types i.e cant be finacle, thirdparty etc
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FileTypeConfig {
        private Long glMaintenanceId;
        private Long fileConfigId;
        private int sheetIndex;
        /** Zero-based sheet indexes for transaction data (Excel multi-sheet). Null falls back to sheetIndex. */
        private List<Integer> dataSheetIndexes;
        private int totalColumns;
        private String delimiter;
        private String customDelimiter;
        private String parsingMethod;  // "delimited", "fixed_width", "xml"
        private String amountFormat; // "single_with_type", "dual", "signed"
        private Map<String, Column> columns;
        private LineFilter lineFilter;
        private TrantypeFilter trantypeFilter;
        private ReferencePipeline referencePipeline;
        private BalanceConfig balanceConfig;
        /** File-level value bindings: extract once from specific file row/col, stamp on every transaction. */
        private List<FileValueBinding> fileValueBindings;

        // Amount Computation
        private Boolean amountComputationEnabled;
        private List<AmountAdjustmentConfig> amountAdjustments;
        // XML configuration
        private String recordPath;  // e.g., "Document.BkToCstmrStmt.Stmt.Ntry"
        private String namespace;
        private Boolean useNamespace;

        // AI reading settings
        private Boolean alwaysUseAiRead;
        private String aiParsingSuggestion;
        private String aiParsingSuggestionReason;
        private String aiReadRules;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Column {
        private String colName;
        private Integer index;
        private Integer startPosition;
        private Integer endPosition;
        private String header;
        private String format;
        private boolean mandatory = true;
        private String type;
        //column extraction params
        private String advancedType;
        private String regexPattern;
        private Integer regexGroup;
        // Bridge extraction fields — reference columns by their configured colName
        private String bridgeColumnName;
        private String comparisonSourceColumnName;
        private String comparisonBridgeColumnName;
        // XML fields
        private String xmlPath;
        private String extractionType;
        private String attributeName;
        private String defaultValue;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FileValueBinding {
        private Long id;
        /** Target TransactionRecord field name (e.g. "columnF", "channel", "refNum") */
        private String targetField;
        /** Row index (0-based) in the raw file to extract the value from */
        private Integer sourceRow;
        /** Column index (0-based) for delimited files */
        private Integer sourceColIndex;
        /** Start character position for fixed-width files */
        private Integer sourceStartPosition;
        /** End character position for fixed-width files */
        private Integer sourceEndPosition;
        /** Optional regex to apply to the extracted raw value */
        private String regexPattern;
        /** Capture group to return (0 = full match) */
        private Integer regexGroup;
        private String header;
        private Boolean enabled;
        private String extractionMode;
        private Integer identifierColumn;
        private String identifierMatchType;
        private String identifierValue;
        private String valueExtractionType;
        private Integer valueColumn;
        private String scopeMode;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LineFilter {
        private List<LineFilterRule> lineFilters;
    }
    
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LineFilterRule {
        private Long id;
        private String type; // skip_header, skip_footer, starts_with, ends_with, contains, equals, matches, is_empty, length_greater, length_less, length_equals
        private String value;
        private Boolean enabled;
        private Integer priority;
        private String regexFlags; // i, m, s, etc. for regex operations
        private Integer captureGroup; // For regex matches - which capture group to extract
        
        // Advanced filtering fields
        private String applyTo; // 'entire_line' | 'column'
        private Integer columnIndex; // Zero-based column position when applyTo='column'
        private Boolean negate; // Invert the match result
        private String logicOperator; // 'AND' | 'OR' - how to combine with next filter
        private String groupId; // For grouping filters (future use)
        private String groupLogic; // 'AND' | 'OR' - logic within group (future use)
        private String action; // 'INCLUDE' | 'EXCLUDE' - what to do when filter matches
        private Boolean caseSensitive; // Case-sensitive text matching
        private String description; // Human-readable documentation
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TrantypeFilter {
        private String tranTypeIdentifier; // 1. amount_columns, 2.column, 3.contains, 4.starts_with, 5.ends_with, 6.regex
        private String tranTypeIdentifierValue;
        private String staticTranType;
        private String colName;
        private String debitIdentifier;  // Legacy single identifier
        private String creditIdentifier; // Legacy single identifier
        // Array-based identifiers
        private List<String> debitIdentifiers;
        private List<String> creditIdentifiers;
        // Negative amount handling
        private Boolean hasNegativeAmounts = false;
        private String negativeAmountHandling = "ignore"; // ignore, invert_type, negatives_as_debit, negatives_as_credit
        // Unmatched transaction type fallback
        private String unmatchedTranType = "unknown"; // unknown, debit, credit
        // Per-side identification methods
        private String debitIdentifierMethod;  // column, contains, starts_with, ends_with, regex (null = use tranTypeIdentifier)
        private String creditIdentifierMethod; // column, contains, starts_with, ends_with, regex (null = use tranTypeIdentifier)
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ReferencePipeline{
        private String globalFallback;
        private List<ReferenceRule> rules;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ReferenceRule {

        private String name;
        private String fallbackValue;

        private Integer priorityOrder = 0;
        private RuleType type;
        private List<RuleCondition> conditions;
        private ConditionLogic conditionLogic;
        private Integer colIndex;
        private Integer startPosition;
        private Integer endPosition;

        //Regex
        private String regex;
        private String flags;
        private Integer captureGroup = 1;

        //substring type
        private Integer substrStart;
        private Integer substrLen;
        private Boolean trimResult = true;

        //combine rule
        private List<Integer> cols;
        private String valueSeparator = "";
        private String prefix;
        private String suffix;
        
        //XML extraction
        private String xmlPath;
        private String attributeName;
        private List<String> xmlPaths;  // For COMBINE rules with multiple XML paths

        // Post-extraction transforms (REGEX rules only)
        private List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.PostTransform> postProcessSteps;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RuleCondition {
        private Integer col;
        private ConditionOperator operator;
        private String value;
        private Boolean caseSensitive = false;
    }

    public enum RuleType {
        DIRECT, REGEX, SUBSTRING, COMBINE, DB_LOOKUP, CROSS_REFERENCE
    }

    public enum ConditionOperator {
        CONTAINS, NOT_CONTAINS,
        EQUALS, NOT_EQUALS,
        MATCHES, NOT_MATCHES,
        IS_EMPTY, NOT_EMPTY,
        STARTS_WITH, ENDS_WITH,
        IN, NOT_IN,
    }

    public enum ConditionLogic {
        AND, OR
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BalanceConfig {
        private Boolean enabled;
        /** Sheet index for balance extraction when balances are on a separate sheet (Excel only). */
        private Integer balanceSheetIndex;
        /** When true, extracts a list of balances from a tabular sheet. */
        private Boolean multiBalanceMode;
        /** Column index (0-based) for the identifier/code column in multi-balance mode. */
        private Integer multiBalanceIdentifierCol;
        /** Column index (0-based) for the opening balance column in multi-balance mode. */
        private Integer multiBalanceOpeningCol;
        /** Column index (0-based) for the closing balance column in multi-balance mode. */
        private Integer multiBalanceClosingCol;
        /** Number of header rows to skip in multi-balance mode. */
        private Integer multiBalanceSkipHeaderRows;
        private Boolean useTransactionFilters;
        private BalanceRule openingBalanceRule;
        private BalanceRule closingBalanceRule;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BalanceRule{
        private Long id;
        private BalanceType balanceType;
        private Boolean enabled;
        private BalanceExtractionMethod extractionMethod;
        // RUNNING_BALANCE fields
        private Integer balanceColumnIndex;
        // STATIC_VALUE fields
        private Integer staticColumnIndex;
        private StaticRowPosition staticRowPosition;
        private Integer staticRowNumber;

        // ROW_IDENTIFIER fields
        private Integer identifierColumnIndex;
        private String identifierValue;
        private IdentifierMatchType identifierMatchType;
        private Integer valueColumnIndex;

        // CALCULATION fields
        private String calculationExpression;
        private List<Integer> calculationColumns;

        // REGEX_EXTRACTION fields
        private String regexPattern;
        private String regexFlags;
        private Integer regexColumnIndex;
        private Integer regexCaptureGroup;
        
        // XML_EXTRACTION fields
        private String xmlRecordPath;
        private String xmlValuePath;
        private String xmlConditionPath;
        private String xmlConditionValue;

        // Common fields
        private Double fallbackValue;
        private String description;

        // CONDITIONAL FILTERING (for RUNNING_BALANCE method)
        private Boolean useConditionalFiltering;
        private SearchDirection searchDirection;
        private ConditionLogic conditionLogic;
        private List<BalanceCondition> conditions;

        // NEW: Multi-source balance extraction (DATABASE_QUERY, CALCULATED)
        private String sourceType; // FILE_EXTRACTION, DATABASE_QUERY, CALCULATED
        private String queryType; // For DATABASE_QUERY
        private String databaseQuery; // SQL query for DATABASE_QUERY
        private java.util.Map<String, String> queryParameters; // Dynamic query parameters

        private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.CalculationConfig calculationConfig;
        private java.util.List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.TransactionFilter> transactionFilters;

        // Balance Verification fields
        private Boolean verifyClosingBalance;
        private Integer verificationWindowSize;
        private Integer verificationDebitColIndex;
        private Integer verificationCreditColIndex;
        private Integer verificationTranTypeColIndex;
        private Integer verificationAmountColIndex;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BalanceCondition {
        private Integer columnIndex;
        private ConditionMatchType matchType;
        private String value;
        private String regexPattern;
        private String regexFlags;
    }


    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AmountAdjustmentConfig {
        private Long id;
        private Integer columnIndex;
        private String operation; // ADD or SUBTRACT
        private String label;
        private Boolean enabled;
        private Integer priority;
    }

    @Getter
    @AllArgsConstructor
    public enum BalanceType {
        OPENING("OPENING"),
        CLOSING("CLOSING");

        private final String value;
    }

    @Getter
    @AllArgsConstructor
    public enum BalanceExtractionMethod {
        RUNNING_BALANCE("RUNNING_BALANCE"),
        STATIC_VALUE("STATIC_VALUE"),
        ROW_IDENTIFIER("ROW_IDENTIFIER"),
        CALCULATION("CALCULATION"),
        CALCULATE_FROM_TRANSACTIONS("CALCULATE_FROM_TRANSACTIONS"),
        DATABASE_QUERY_BALANCE("DATABASE_QUERY_BALANCE"),
        REGEX_EXTRACTION("REGEX_EXTRACTION"),
        XML_EXTRACTION("XML_EXTRACTION");


        private final String value;
    }

    @Getter
    @AllArgsConstructor
    public enum IdentifierMatchType {
        EQUALS("EQUALS"),
        CONTAINS("CONTAINS"),
        STARTS_WITH("STARTS_WITH"),
        ENDS_WITH("ENDS_WITH"),
        REGEX("REGEX");

        private final String value;
    }

    @Getter
    @AllArgsConstructor
    public enum SearchDirection {
        FIRST("FIRST"),
        LAST("LAST");

        private final String value;
    }

    @Getter
    @AllArgsConstructor
    public enum ConditionMatchType {
        CONTAINS("CONTAINS"),
        EQUALS("EQUALS"),
        STARTS_WITH("STARTS_WITH"),
        ENDS_WITH("ENDS_WITH"),
        REGEX("REGEX"),
        IS_EMPTY("IS_EMPTY"),
        IS_NOT_EMPTY("IS_NOT_EMPTY");

        private final String value;
    }

    @Getter
    @AllArgsConstructor
    public enum StaticRowPosition {
        FIRST("FIRST"),
        LAST("LAST"),
        SPECIFIC("SPECIFIC");

        private final String value;
    }


    public static   ProductsConfig loadFromFile(String filepath) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        return mapper.readValue(new File(filepath), ProductsConfig.class);
    }
}

