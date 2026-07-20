package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class GFRColumnConfigRequest {
    private Long id;
    private String colName;
    private Integer colIndex;
    private Integer startPosition;
    private Integer endPosition;
    private String header;
    private String format;
    private Boolean mandatory;
    private String type;

    //column extraction params
    private String advancedType;
    private String regexPattern;
    private Integer regexGroup;

    // Bridge extraction fields — reference columns by their configured colName
    private String bridgeColumnName;
    private String comparisonSourceColumnName;
    private String comparisonBridgeColumnName;

    // XML parsing fields
    private String xmlPath;  // e.g., "Amt" or "BkTxCd.Prtry.Cd" or "Amount@currency"
    private String extractionType;  // 'element', 'attribute', 'mixed'
    private String attributeName;
    private String defaultValue;
}
