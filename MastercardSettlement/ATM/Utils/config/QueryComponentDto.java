package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.*;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class QueryComponentDto {
    private String componentName;
    private String sourceTable;
    private String aggregationType;
    private String aggregationField;
    private Boolean useAbsoluteValue;
    private Boolean useCoalesce;
    private String coalesceDefault;
    private Boolean useCastReplace;
    private String combineOperator;
    private Integer componentOrder;
    private List<ComponentConditionDto> conditions = new ArrayList<>();
}
