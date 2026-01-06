package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * DTO for balance extraction preview results
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BalanceExtractionResult {

    @JsonProperty("openingBalance")
    private Double openingBalance;

    @JsonProperty("closingBalance")
    private Double closingBalance;

    @JsonProperty("openingSource")
    private String openingSource;

    @JsonProperty("closingSource")
    private String closingSource;

    @JsonProperty("status")
    private ExtractionStatus status;

    @JsonProperty("errors")
    @Builder.Default
    private List<String> errors = new ArrayList<>();

    public enum ExtractionStatus {
        SUCCESS,   // Both opening and closing extracted (if enabled)
        PARTIAL,   // Only one extracted successfully
        FAILED     // None extracted successfully
    }

    /**
     * Add an error message to the errors list
     */
    public void addError(String error) {
        if (this.errors == null) {
            this.errors = new ArrayList<>();
        }
        this.errors.add(error);
    }
}
