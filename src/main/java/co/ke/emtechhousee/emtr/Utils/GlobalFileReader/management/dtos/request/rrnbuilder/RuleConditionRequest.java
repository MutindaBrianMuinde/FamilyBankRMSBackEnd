package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RuleConditionRequest {
    private Long colIndex;
    private String operator;
    private String value;
    private Boolean caseSensitive;
}
