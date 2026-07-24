package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BalanceConfigRequest {

    @JsonProperty("id")
    private Long id;

    @NotNull(message = "Enabled flag is required")
    @JsonProperty("enabled")
    private Boolean enabled;

    /** Sheet index for balance extraction when balances are on a separate sheet (Excel only). */
    @JsonProperty("balanceSheetIndex")
    private Integer balanceSheetIndex;

    /**
     * When true, extracts a list of balances from a tabular sheet.
     * Each row provides an identifier + opening/closing balance.
     * Mutually exclusive with openingBalanceRule/closingBalanceRule.
     */
    @JsonProperty("multiBalanceMode")
    private Boolean multiBalanceMode;

    /** Column index (0-based) for the identifier/code column in multi-balance mode. */
    @JsonProperty("multiBalanceIdentifierCol")
    private Integer multiBalanceIdentifierCol;

    /** Column index (0-based) for the opening balance column in multi-balance mode. */
    @JsonProperty("multiBalanceOpeningCol")
    private Integer multiBalanceOpeningCol;

    /** Column index (0-based) for the closing balance column in multi-balance mode. */
    @JsonProperty("multiBalanceClosingCol")
    private Integer multiBalanceClosingCol;

    /** Number of header rows to skip in multi-balance mode (default 0). */
    @JsonProperty("multiBalanceSkipHeaderRows")
    private Integer multiBalanceSkipHeaderRows;

    @JsonProperty("useTransactionFilters")
    private Boolean useTransactionFilters;

    @Valid
    @JsonProperty("openingBalanceRule")
    private BalanceRuleRequest openingBalanceRule;

    @Valid
    @JsonProperty("closingBalanceRule")
    private BalanceRuleRequest closingBalanceRule;
}