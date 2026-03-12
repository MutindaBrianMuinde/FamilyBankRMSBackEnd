package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Source of opening balance for CALCULATED balance type.
 * Determines where the initial balance value comes from before applying transactions.
 */
@Getter
@AllArgsConstructor
public enum OpeningBalanceSource {
    /**
     * Use the result from openingBalanceRule
     * (can be DATABASE_QUERY or FILE_EXTRACTION with full dynamic capabilities)
     */
    OPENING_RULE("opening_rule"),
    
    /**
     * Use a hard-coded static value
     * (useful for first day of operations or testing)
     */
    STATIC_VALUE("static_value"),
    
    /**
     * Execute a separate database query
     * (independent from openingBalanceRule)
     */
    QUERY("query");

    @JsonValue
    private final String value;

    /**
     * Deserialize from JSON - handles both "opening_rule" and "OPENING_RULE" formats.
     */
    @JsonCreator
    public static OpeningBalanceSource fromValue(String value) {
        if (value == null) return null;
        for (OpeningBalanceSource source : values()) {
            if (source.value.equalsIgnoreCase(value) || source.name().equalsIgnoreCase(value)) {
                return source;
            }
        }
        throw new IllegalArgumentException("Unknown OpeningBalanceSource: " + value);
    }
}
