package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ColumnConfig {
    private String colName;
    private Integer index;
    private Integer startPosition;
    private Integer endPosition;
    private String format;
    private String type;
    private boolean mandatory;
    
    // XML parsing fields
    private String xmlPath;
    
    //Extraction type: 'element', 'attribute', or 'mixed'
    private String extractionType;
    private String attributeName;
    private String defaultValue;

    //column extraction params
    private String advancedType;
    private String regexPattern;
    private Integer regexGroup;

    // Bridge extraction fields — reference columns by their configured colName
    private String bridgeColumnName;
    private String comparisonSourceColumnName;
    private String comparisonBridgeColumnName;

    public boolean isBridgeBased() {
        return "bridge".equalsIgnoreCase(advancedType);
    }

    public boolean isIndexBased() {
        return index != null && index >= 0;
    }

    public boolean isPositionBased() {
        return startPosition != null && endPosition != null && 
               startPosition >= 0 && endPosition > startPosition;
    }

    public boolean isXmlBased() {
        return xmlPath != null && !xmlPath.trim().isEmpty();
    }

    public boolean isValid() {
        return isIndexBased() || isPositionBased() || isXmlBased();
    }
}
