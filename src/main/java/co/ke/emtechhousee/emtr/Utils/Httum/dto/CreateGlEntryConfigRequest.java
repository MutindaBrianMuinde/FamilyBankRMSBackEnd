package co.ke.emtechhousee.emtr.Utils.Httum.dto;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.GlEntryConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class CreateGlEntryConfigRequest {
    @NotNull(message = "Entry Type is required")
    private GlEntryConfig.EntryType entryType;

    @NotNull(message = "Account Type is required")
    private HttumConfig.AccountType accountType;

    @NotNull(message = "Entry Order is required")
    private Integer entryOrder;

    @NotNull(message = "Amount Source is required")
    private GlEntryConfig.AmountSource amountSource;

    private BigDecimal percentageValue;
    private BigDecimal fixedAmount;
    private String amountColumn;

    @Valid
    @NotNull(message = "Narration Configuration is required")
    private CreateNarrationConfigRequest narrationConfig;
}
