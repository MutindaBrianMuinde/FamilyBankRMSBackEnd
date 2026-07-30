package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Operation to apply when calculating balance from transactions.
 * Determines whether to add or subtract transaction amounts.
 */
@Getter
@AllArgsConstructor
public enum BalanceOperation {
    /**
     * Add transaction amount to balance
     */
    ADD("ADD"),
    
    /**
     * Subtract transaction amount from balance
     */
    SUBTRACT("SUBTRACT");

    @JsonValue
    private final String value;

    /**
     * Deserialize from JSON - handles both "ADD" and "add" formats.
     */
    @JsonCreator
    public static BalanceOperation fromValue(String value) {
        if (value == null) return null;
        for (BalanceOperation op : values()) {
            if (op.value.equalsIgnoreCase(value) || op.name().equalsIgnoreCase(value)) {
                return op;
            }
        }
        throw new IllegalArgumentException("Unknown BalanceOperation: " + value);
    }
}
