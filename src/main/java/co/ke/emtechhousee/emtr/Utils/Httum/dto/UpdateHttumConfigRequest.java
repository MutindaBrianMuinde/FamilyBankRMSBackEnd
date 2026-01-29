package co.ke.emtechhousee.emtr.Utils.Httum.dto;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class UpdateHttumConfigRequest {
    @NotNull(message = "Source Type is required")
    @JsonProperty("sourceType")
    private HttumConfig.SourceAccountType sourceType;

    @NotNull(message = "Customer Account Column is required")
    @JsonProperty("customerAccountColumn")
    private String customerAccountColumn;

    @Valid
    @NotNull(message = "At least one GL entry configuration is required")
    @JsonProperty("glEntryConfigs")
    private List<CreateHttumConfigRequest.GlEntryConfigRequest> glEntryConfigs;

    @NotNull(message = "Transaction category is required")
    private HttumConfig.TransactionCategory transactionCategory;
}
