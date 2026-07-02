package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ComponentConditionDto {
    private String fieldName;
    private String operator;
    private String fieldValue;
    private Boolean isParameter;
    private String logicalOperator;
    private Integer conditionOrder;
}
