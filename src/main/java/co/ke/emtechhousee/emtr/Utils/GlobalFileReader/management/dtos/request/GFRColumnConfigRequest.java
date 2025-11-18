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
}
