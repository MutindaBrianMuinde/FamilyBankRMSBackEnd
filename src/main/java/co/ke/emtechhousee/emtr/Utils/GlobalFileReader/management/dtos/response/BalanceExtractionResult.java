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
 * DTO for balance extraction preview results.
 * Supports both single-balance mode (openingBalance/closingBalance) and
 * multi-balance mode (balancesList with one entry per identifier row).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BalanceExtractionResult {

    // --- Single-balance mode fields ---
    @JsonProperty("openingBalance")
    private Double openingBalance;

    @JsonProperty("closingBalance")
    private Double closingBalance;

    @JsonProperty("openingSource")
    private String openingSource;

    @JsonProperty("closingSource")
    private String closingSource;

    // --- Multi-balance mode fields ---
    @JsonProperty("multiBalanceMode")
    private Boolean multiBalanceMode;

    @JsonProperty("balancesList")
    private List<MultiBalanceEntry> balancesList;

    // --- Common fields ---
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
     * A single row entry from multi-balance extraction.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MultiBalanceEntry {
        private String identifier;
        private Double openingBalance;
        private Double closingBalance;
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
