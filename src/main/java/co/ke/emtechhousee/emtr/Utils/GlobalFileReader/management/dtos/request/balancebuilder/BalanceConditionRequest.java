package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionMatchType;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BalanceConditionRequest {

    @JsonProperty("id")
    private Long id;

    @NotNull(message = "Column index is required")
    @Min(value = 0, message = "Column index must be at least 0")
    @JsonProperty("columnIndex")
    private Integer columnIndex;

    @NotNull(message = "Match type is required")
    @JsonProperty("matchType")
    private ConditionMatchType matchType;

    @Size(max = 500, message = "Value too long")
    @JsonProperty("value")
    private String value;

    @Size(max = 500, message = "Regex pattern too long")
    @JsonProperty("regexPattern")
    private String regexPattern;

    @Size(max = 10, message = "Regex flags too long")
    @JsonProperty("regexFlags")
    private String regexFlags;
}
