package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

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

    private final String value;
}
