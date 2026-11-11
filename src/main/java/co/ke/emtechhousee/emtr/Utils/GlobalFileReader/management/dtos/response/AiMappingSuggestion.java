package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiMappingSuggestion {
    private String colName;
    private Integer columnIndex;
    private String sourceHeader;
    private Double confidence;
    private String reason;
}
