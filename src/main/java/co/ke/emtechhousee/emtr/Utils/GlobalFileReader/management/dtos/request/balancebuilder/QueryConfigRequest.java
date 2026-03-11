package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.Map;

/**
 * DTO for database query configuration
 * Used when openingBalanceSource = "query" in CalculationConfigRequest
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class QueryConfigRequest {

    @NotNull(message = "Query is required")
    @JsonProperty("query")
    private String query;

    @JsonProperty("parameters")
    private Map<String, String> parameters;
}
