package co.ke.emtechhousee.emtr.Utils.Httum.dto;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.GlEntryConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.NarrationConfig;
import jakarta.validation.Valid;

import java.math.BigDecimal;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class CreateHttumConfigRequest {

    @NotNull(message = "Module Type ID is required")
    @JsonProperty("moduleTypeId")
    private Long moduleTypeId;

    @NotNull(message = "Source Type is required")
    @JsonProperty("sourceType")
    private HttumConfig.SourceAccountType sourceType;

    @NotNull(message = "Customer Account Column is required")
    @JsonProperty("customerAccountColumn")
    private String customerAccountColumn;

    @Valid
    @NotNull(message = "At least one GL entry configuration is required")
    @JsonProperty("glEntryConfigs")
    private List<GlEntryConfigRequest> glEntryConfigs;
    @NotNull(message = "Transaction category is required")
    private HttumConfig.TransactionCategory transactionCategory;
    private String sourceCode;
    private String uploadStat;
    private String ccyCd;
    private String txnCode;


    // Inner class for GL Entry Config
    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class GlEntryConfigRequest {

        @NotNull(message = "Entry Type is required")
        @JsonProperty("entryType")
        private GlEntryConfig.EntryType entryType;

        @NotNull(message = "Account Type is required")
        @JsonProperty("accountType")
        private HttumConfig.AccountType accountType;

        @NotNull(message = "Entry Order is required")
        @JsonProperty("entryOrder")
        private Integer entryOrder;

        @NotNull(message = "Amount Source is required")
        @JsonProperty("amountSource")
        private GlEntryConfig.AmountSource amountSource;

        @JsonProperty("percentageValue")
        private BigDecimal percentageValue;

        @JsonProperty("fixedAmount")
        private BigDecimal fixedAmount;

        @JsonProperty("amountColumn")
        private String amountColumn;
        private String instrumentNo;


        @Valid
        @NotNull(message = "Narration Configuration is required")
        @JsonProperty("narrationConfig")
        private NarrationConfigRequest narrationConfig;


    }

    // Inner class for Narration Config
    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class NarrationConfigRequest {

        @JsonProperty("customText")
        private String customText;

        @JsonProperty("columnName")
        private String columnName;

        @NotNull(message = "Text Position is required")
        @JsonProperty("textPosition")
        private NarrationConfig.TextPosition textPosition;

        @JsonProperty("separator")
        private String separator;

        @NotNull(message = "Use Column flag is required")
        @JsonProperty("useColumn")
        private Boolean useColumn;

        @NotNull(message = "Use Custom Text flag is required")
        @JsonProperty("useCustomText")
        private Boolean useCustomText;
    }
}