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

    @Valid
    @JsonProperty("openingBalanceRule")
    private BalanceRuleRequest openingBalanceRule;

    @Valid
    @JsonProperty("closingBalanceRule")
    private BalanceRuleRequest closingBalanceRule;
}