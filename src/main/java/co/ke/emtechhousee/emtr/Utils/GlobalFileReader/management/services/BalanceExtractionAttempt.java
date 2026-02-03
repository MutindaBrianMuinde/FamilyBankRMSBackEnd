package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * Represents the result of a balance extraction attempt.
 * Distinguishes between:
 * - Successful extraction (even if value is 0.0)
 * - Failed extraction that used fallback value
 * - Failed extraction with no fallback (defaults to 0.0)
 */
@Data
@AllArgsConstructor
public class BalanceExtractionAttempt {
    private final Double value;
    private final boolean extractionSucceeded;
    private final boolean usedFallback;

    /**
     * Create a successful extraction result
     */
    public static BalanceExtractionAttempt success(Double value) {
        return new BalanceExtractionAttempt(value != null ? value : 0.0, true, false);
    }

    /**
     * Create a failed extraction that used fallback
     */
    public static BalanceExtractionAttempt withFallback(Double fallbackValue) {
        return new BalanceExtractionAttempt(
            fallbackValue != null ? fallbackValue : 0.0, 
            false, 
            fallbackValue != null
        );
    }

    /**
     * Create a failed extraction with no fallback (defaults to 0.0)
     */
    public static BalanceExtractionAttempt failed() {
        return new BalanceExtractionAttempt(0.0, false, false);
    }

    /**
     * Get the final balance value (never null)
     */
    public double getValue() {
        return value != null ? value : 0.0;
    }

    /**
     * Check if extraction completely failed (no extracted value and no fallback)
     */
    public boolean isTotalFailure() {
        return !extractionSucceeded && !usedFallback;
    }
}
