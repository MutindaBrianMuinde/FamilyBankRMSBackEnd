package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Source type for balance extraction.
 * Determines where the balance value comes from.
 */
@Getter
@AllArgsConstructor
public enum BalanceSourceType {
    /**
     * Extract balance from uploaded file using configured extraction method
     * (RUNNING_BALANCE, STATIC_VALUE, ROW_IDENTIFIER, etc.)
     */
    FILE_EXTRACTION("FILE_EXTRACTION"),
    
    /**
     * Query balance from database table using SQL query
     * (e.g., previous day's closing balance from gl_balance table)
     */
    DATABASE_QUERY("DATABASE_QUERY"),
    
    /**
     * Calculate balance from opening balance + filtered transactions
     * Formula: opening + (creditOp * credits) + (debitOp * debits)
     */
    CALCULATED("CALCULATED");

    private final String value;
}
