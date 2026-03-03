package co.ke.emtechhousee.emtr.Utils.Httum.dto;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.GlEntryConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.NarrationConfig;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class HttumConfigDto {

    @JsonProperty("id")
    private Long id;

    @JsonProperty("moduleTypeId")
    private Long moduleTypeId;

    @JsonProperty("moduleName")
    private String moduleName;

    @JsonProperty("sourceType")
    private HttumConfig.SourceAccountType sourceType;

    @JsonProperty("customerAccountColumn")
    private String customerAccountColumn;

    @JsonProperty("status")
    private Boolean status;

    @JsonProperty("approvalStatus")
    private HttumConfig.ApprovalStatus approvalStatus;

    @JsonProperty("createdBy")
    private String createdBy;

    @JsonProperty("updatedBy")
    private String updatedBy;

    @JsonProperty("approvedBy")
    private String approvedBy;

    @JsonProperty("rejectedBy")
    private String rejectedBy;

    @JsonProperty("rejectionReason")
    private String rejectionReason;

    @JsonProperty("createdAt")
    private LocalDateTime createdAt;

    @JsonProperty("updatedAt")
    private LocalDateTime updatedAt;

    @JsonProperty("approvedAt")
    private LocalDateTime approvedAt;

    @JsonProperty("rejectedAt")
    private LocalDateTime rejectedAt;

    @JsonProperty("glEntryConfigs")
    private List<GlEntryConfigDto> glEntryConfigs = new ArrayList<>();

    private HttumConfig.TransactionCategory transactionCategory;

    private String sourceCode;
    private String uploadStat;
    private String ccyCd;
    private String txnCode;

    // Inner class for GL Entry Config DTO
    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class GlEntryConfigDto {

        @JsonProperty("id")
        private Long id;

        @JsonProperty("entryType")
        private GlEntryConfig.EntryType entryType;

        @JsonProperty("accountType")
        private HttumConfig.AccountType accountType;

        @JsonProperty("entryOrder")
        private Integer entryOrder;

        @JsonProperty("amountSource")
        private GlEntryConfig.AmountSource amountSource;

        @JsonProperty("percentageValue")
        private BigDecimal percentageValue;

        @JsonProperty("fixedAmount")
        private BigDecimal fixedAmount;

        @JsonProperty("amountColumn")
        private String amountColumn;

        @JsonProperty("narrationConfig")
        private NarrationConfigDto narrationConfig;
        private String instrumentNo;

    }

    // Inner class for Narration Config DTO
    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class NarrationConfigDto {

        @JsonProperty("id")
        private Long id;

        @JsonProperty("customText")
        private String customText;

        @JsonProperty("columnName")
        private String columnName;

        @JsonProperty("textPosition")
        private NarrationConfig.TextPosition textPosition;

        @JsonProperty("separator")
        private String separator;

        @JsonProperty("useColumn")
        private Boolean useColumn;

        @JsonProperty("useCustomText")
        private Boolean useCustomText;
    }
}





