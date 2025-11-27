package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionOperator;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RuleConditionRequest {
    private Integer col;
    private ConditionOperator operator;
    private String value;
    private Boolean caseSensitive;
}
