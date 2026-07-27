package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ProductsConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceSourceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.SearchDirection;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionLogic;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BalanceRuleRequest {

    @JsonProperty("id")
    private Long id;

    @NotNull(message = "Balance type is required")
    @JsonProperty("balanceType")
    private BalanceType balanceType; // "OPENING" or "CLOSING"

    @NotNull(message = "Enabled flag is required")
    @JsonProperty("enabled")
    private Boolean enabled;

    // ========== NEW FIELDS FOR MULTI-SOURCE BALANCE EXTRACTION ==========

    /**
     * Source type for balance extraction (NEW)
     * Default: FILE_EXTRACTION for backward compatibility
     */
    @JsonProperty("sourceType")
    private BalanceSourceType sourceType = BalanceSourceType.FILE_EXTRACTION;

    /**
     * Query type identifier for DATABASE_QUERY source (NEW)
     */
    @JsonProperty("queryType")
    private String queryType;

    /**
     * SQL query for DATABASE_QUERY source (NEW)
     */
    @JsonProperty("databaseQuery")
    private String databaseQuery;

    /**
     * Named parameters for database query (NEW)
     */
    @JsonProperty("queryParameters")
    private Map<String, String> queryParameters = new HashMap<>();

    /**
     * Calculation configuration for CALCULATED source (NEW)
     */
    @Valid
    @JsonProperty("calculationConfig")
    private CalculationConfigRequest calculationConfig;

    // ========== EXISTING FILE_EXTRACTION FIELDS ==========

    @JsonProperty("extractionMethod")
    private BalanceExtractionMethod extractionMethod;

    // RUNNING_BALANCE
    @JsonProperty("balanceColumnIndex")
    private Integer balanceColumnIndex;

    // STATIC_VALUE
    @JsonProperty("staticColumnIndex")
    private Integer staticColumnIndex;

    @JsonProperty("staticRowPosition")
    private StaticRowPosition staticRowPosition; // "FIRST", "LAST", "SPECIFIC"

    @Min(value = 1, message = "Row number must be at least 1")
    @JsonProperty("staticRowNumber")
    private Integer staticRowNumber;

    // ROW_IDENTIFIER
    @JsonProperty("identifierColumnIndex")
    private Integer identifierColumnIndex;

    @JsonProperty("identifierValue")
    private String identifierValue;

    @JsonProperty("identifierMatchType")
    private IdentifierMatchType identifierMatchType; // "EQUALS", "CONTAINS", etc.

    @JsonProperty("valueColumnIndex")
    private Integer valueColumnIndex;

    // CALCULATION
    @Size(max = 500, message = "Calculation expression too long")
    @JsonProperty("calculationExpression")
    private String calculationExpression;

    @JsonProperty("calculationColumns")
    private List<Integer> calculationColumns;

    // REGEX_EXTRACTION
    @Size(max = 500, message = "Regex pattern too long")
    @JsonProperty("regexPattern")
    private String regexPattern;

    @Size(max = 10, message = "Regex flags too long")
    @JsonProperty("regexFlags")
    private String regexFlags;

    @JsonProperty("regexColumnIndex")
    private Integer regexColumnIndex;

    @Min(value = 1, message = "Capture group must be at least 1")
    @JsonProperty("regexCaptureGroup")
    private Integer regexCaptureGroup;

    // XML_EXTRACTION
    @Size(max = 500, message = "XML record path too long")
    @JsonProperty("xmlRecordPath")
    private String xmlRecordPath;  // e.g., "Document.BkToCstmrStmt.Stmt.Bal"

    @Size(max = 500, message = "XML value path too long")
    @JsonProperty("xmlValuePath")
    private String xmlValuePath;  // e.g., "Amt"

    @Size(max = 500, message = "XML condition path too long")
    @JsonProperty("xmlConditionPath")
    private String xmlConditionPath;  // e.g., "Tp.CdOrPrtry.Cd"

    @Size(max = 100, message = "XML condition value too long")
    @JsonProperty("xmlConditionValue")
    private String xmlConditionValue;  // e.g., "CLBD" or "PRCD"

    // Common
    @JsonProperty("fallbackValue")
    private Double fallbackValue;

    @Size(max = 500, message = "Description too long")
    @JsonProperty("description")
    private String description;

    // CONDITIONAL FILTERING (for RUNNING_BALANCE method)
    @JsonProperty("useConditionalFiltering")
    private Boolean useConditionalFiltering;

    @JsonProperty("searchDirection")
    private SearchDirection searchDirection;

    @JsonProperty("conditionLogic")
    private ConditionLogic conditionLogic;

    @Valid
    @JsonProperty("conditions")
    private List<BalanceConditionRequest> conditions;

    // Balance Verification fields
    @JsonProperty("verifyClosingBalance")
    private Boolean verifyClosingBalance;

    @JsonProperty("verificationWindowSize")
    private Integer verificationWindowSize;

    @JsonProperty("verificationDebitColIndex")
    private Integer verificationDebitColIndex;

    @JsonProperty("verificationCreditColIndex")
    private Integer verificationCreditColIndex;

    @JsonProperty("verificationTranTypeColIndex")
    private Integer verificationTranTypeColIndex;

    @JsonProperty("verificationAmountColIndex")
    private Integer verificationAmountColIndex;
}