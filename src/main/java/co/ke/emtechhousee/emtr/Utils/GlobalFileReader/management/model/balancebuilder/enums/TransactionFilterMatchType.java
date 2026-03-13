package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Match type for transaction filtering.
 * Determines how to compare transaction column values against filter criteria.
 */
@Getter
@AllArgsConstructor
public enum TransactionFilterMatchType {
    /**
     * Exact string match (case-sensitive by default)
     */
    EXACT("EXACT"),
    
    /**
     * Contains substring
     */
    CONTAINS("CONTAINS"),
    
    /**
     * Starts with prefix
     */
    STARTS_WITH("STARTS_WITH"),
    
    /**
     * Ends with suffix
     */
    ENDS_WITH("ENDS_WITH"),
    
    /**
     * Regex pattern match
     */
    REGEX("REGEX"),
    
    /**
     * Greater than (numeric comparison)
     */
    GREATER_THAN("GREATER_THAN"),
    
    /**
     * Less than (numeric comparison)
     */
    LESS_THAN("LESS_THAN"),
    
    /**
     * Equals (supports both string and numeric)
     */
    EQUALS("EQUALS"),
    
    /**
     * Not equals (supports both string and numeric)
     */
    NOT_EQUALS("NOT_EQUALS"),
    
    /**
     * Value in list (comma-separated)
     */
    IN("IN"),
    
    /**
     * Value not in list (comma-separated)
     */
    NOT_IN("NOT_IN"),
    
    /**
     * Numeric value between min and max (format: "min,max")
     */
    BETWEEN("BETWEEN"),
    
    /**
     * Column value is empty
     */
    IS_EMPTY("IS_EMPTY"),
    
    /**
     * Column value is not empty
     */
    IS_NOT_EMPTY("IS_NOT_EMPTY");

    private final String value;
}
