package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * DTO for transaction filter configuration in CALCULATED balance source.
 * Uses the same LINE_IDENTIFIER_TYPES architecture as Step 2 line filtering:
 *   type + applyTo + columnIndex for targeting, action for include/exclude.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TransactionFilterRequest {

    @JsonProperty("id")
    private Long id;

    @NotNull(message = "Filter type is required")
    @Size(max = 50, message = "Filter type too long")
    @JsonProperty("type")
    private String type;

    @Size(max = 5000, message = "Value too long")
    @JsonProperty("value")
    private String value;

    @NotNull(message = "applyTo is required")
    @JsonProperty("applyTo")
    private String applyTo = "entire_line";

    @JsonProperty("columnIndex")
    private Integer columnIndex;

    @NotNull(message = "Action is required")
    @JsonProperty("action")
    private String action = "INCLUDE";

    @Size(max = 10, message = "Regex flags too long")
    @JsonProperty("regexFlags")
    private String regexFlags;

    @JsonProperty("captureGroup")
    private Integer captureGroup;

    @JsonProperty("negate")
    private Boolean negate = false;

    @NotNull(message = "Enabled flag is required")
    @JsonProperty("enabled")
    private Boolean enabled = true;

    @NotNull(message = "Priority is required")
    @Min(value = 0, message = "Priority must be at least 0")
    @JsonProperty("priority")
    private Integer priority;

    @JsonProperty("logicOperator")
    private String logicOperator = "AND";

    @JsonProperty("caseSensitive")
    private Boolean caseSensitive = false;

    @Size(max = 1000, message = "Description too long")
    @JsonProperty("description")
    private String description;
}
