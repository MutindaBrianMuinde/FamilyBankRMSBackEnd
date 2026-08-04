package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceOperation;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.OpeningBalanceSource;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * DTO for calculation configuration in CALCULATED balance source
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CalculationConfigRequest {

    @NotNull(message = "useOpeningBalance is required")
    @JsonProperty("useOpeningBalance")
    private Boolean useOpeningBalance = true;

    @NotNull(message = "openingBalanceSource is required")
    @JsonProperty("openingBalanceSource")
    private OpeningBalanceSource openingBalanceSource = OpeningBalanceSource.OPENING_RULE;

    @JsonProperty("staticOpeningValue")
    private BigDecimal staticOpeningValue;

    @Valid
    @JsonProperty("openingBalanceQuery")
    private QueryConfigRequest openingBalanceQuery;

    @NotNull(message = "applyTransactionFiltering is required")
    @JsonProperty("applyTransactionFiltering")
    private Boolean applyTransactionFiltering = false;

    @JsonProperty("tranTypeSource")
    private String tranTypeSource = "use_step2_config";

    @JsonProperty("customTranTypeConfig")
    private Map<String, Object> customTranTypeConfig;

    @Valid
    @JsonProperty("transactionFilters")
    @Builder.Default
    private List<TransactionFilterRequest> transactionFilters = new ArrayList<>();

    @NotNull(message = "filterLogic is required")
    @JsonProperty("filterLogic")
    private String filterLogic = "AND"; // AND or OR

    @NotNull(message = "debitOperation is required")
    @JsonProperty("debitOperation")
    private BalanceOperation debitOperation = BalanceOperation.SUBTRACT;

    @NotNull(message = "creditOperation is required")
    @JsonProperty("creditOperation")
    private BalanceOperation creditOperation = BalanceOperation.ADD;

    @NotNull(message = "includeAllTransactions is required")
    @JsonProperty("includeAllTransactions")
    private Boolean includeAllTransactions = true;
}
