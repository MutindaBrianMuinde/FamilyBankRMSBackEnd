package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto;

import lombok.Data;
import java.util.List;

/**
 * DTO for Query Component as per QUERY_BUILDER_GUIDE.md
 * Represents a single query component with table, aggregation, and conditions.
 */
@Data
public class QueryComponentDto {
    private String componentName;
    private String sourceTable;
    private String aggregationType;    // SUM, COUNT, AVG, MAX, MIN
    private String aggregationField;   // column to aggregate, e.g. "amount"
    private Boolean useAbsoluteValue;
    private Boolean useCoalesce;
    private String coalesceDefault;
    private Boolean useCastReplace;
    private String combineOperator;    // NONE, ADD, SUBTRACT, MULTIPLY, DIVIDE
    private Integer componentOrder;
    private List<ConditionDto> conditions;
}
