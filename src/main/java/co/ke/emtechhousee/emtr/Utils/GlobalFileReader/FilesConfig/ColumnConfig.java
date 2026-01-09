package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Configuration class that supports both column-based (index) and position-based (startPos/endPos) field extraction.
 * This allows flexibility in parsing files where data can be:
 * 1. Delimited and accessed by column index (e.g., CSV with pipe delimiter)
 * 2. Fixed-width format accessed by character positions (e.g., pos 23-45 for amount)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ColumnConfig {
    /**
     * Column name/identifier (e.g., "tranDate", "accountNumber")
     */
    private String colName;
    
    /**
     * Column index for delimited files (0-based index)
     * Set to -1 or null if not using index-based extraction
     */
    private Integer index;
    
    /**
     * Start position for fixed-width/position-based extraction (0-based)
     * Used when parsingMethod is "position_based"
     */
    private Integer startPosition;
    
    /**
     * End position for fixed-width/position-based extraction (exclusive)
     * Used when parsingMethod is "position_based"
     */
    private Integer endPosition;
    
    /**
     * Format string for date/time fields (e.g., "yyyy-MM-dd", "dd/MM/yyyy")
     */
    private String format;
    
    /**
     * Data type of the column (e.g., "string", "decimal", "date")
     */
    private String type;
    
    /**
     * Whether this field is mandatory
     */
    private boolean mandatory;
    
    // XML parsing fields
    /**
     * XML path for element/attribute extraction (e.g., "Amt" or "BkTxCd.Prtry.Cd" or "Amount@currency")
     */
    private String xmlPath;
    
    /**
     * Extraction type: 'element', 'attribute', or 'mixed'
     */
    private String extractionType;
    
    /**
     * Attribute name (deprecated - use xmlPath with @ notation instead)
     */
    private String attributeName;
    
    /**
     * Default value if extraction fails
     */
    private String defaultValue;
    
    /**
     * Check if this column uses index-based extraction
     */
    public boolean isIndexBased() {
        return index != null && index >= 0;
    }
    
    /**
     * Check if this column uses position-based extraction
     */
    public boolean isPositionBased() {
        return startPosition != null && endPosition != null && 
               startPosition >= 0 && endPosition > startPosition;
    }
    
    /**
     * Check if this column uses XML extraction
     */
    public boolean isXmlBased() {
        return xmlPath != null && !xmlPath.trim().isEmpty();
    }
    
    /**
     * Validate that the column has proper configuration
     */
    public boolean isValid() {
        return isIndexBased() || isPositionBased() || isXmlBased();
    }
}
