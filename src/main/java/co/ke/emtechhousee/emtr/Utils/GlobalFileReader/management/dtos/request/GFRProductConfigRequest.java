package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.ReferencePipelineRequest;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class GFRProductConfigRequest {
    private Long id;
    private String reconType;
    private String fileType;
    private String mgtType;

    private SourceType sourceType;
    private Long fileConfigId;
    private Long glMaintenanceId;
    private String glMaintenanceName;
    private Long sessionId;
    private Long moduleTypeId;

    private int skipLines;
    private String delimiter;
    private String customDelimiter;
    private String parsingMethod;
    private String configName;
    private int sheetIndex;
    @com.fasterxml.jackson.annotation.JsonSetter
    public void setTotalColumns(Object val) {
        if (val instanceof Number) this.totalColumns = ((Number) val).intValue();
        else if (val instanceof String) { try { this.totalColumns = Integer.parseInt((String) val); } catch (Exception ignored) {} }
    }
    private int totalColumns;
    private String amountFormat;

    /** Zero-based indexes of sheets to read transaction data from (Excel only). */
    private List<Integer> dataSheetIndexes;

    // XML-specific fields
    private String recordPath;  // e.g., "Document.BkToCstmrStmt.Stmt.Ntry"
    private String namespace;
    private Boolean useNamespace;

    private List<GFRColumnConfigRequest> columns;
    @Builder.Default
    private List<LineFilterRuleRequest> lineFilters = new ArrayList<>();
    private GFRTrantypeFilterRequest trantypeFilter;
    private ReferencePipelineRequest referencePipeline;
    private BalanceConfigRequest balanceConfig;
    private List<FileValueBindingRequest> fileValueBindings;

    // Amount Computation
    private Boolean amountComputationEnabled;
    private List<AmountAdjustmentRequest> amountAdjustments;

    // AI reading settings
    private Boolean alwaysUseAiRead;
    private String aiParsingSuggestion;
    private String aiParsingSuggestionReason;
    /** Module-specific fixed rules appended to every AI read prompt for this file type. */
    private String aiReadRules;
}
