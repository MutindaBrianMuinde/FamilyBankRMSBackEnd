package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto;

import lombok.Data;

/**
 * DTO for Query Condition as per QUERY_BUILDER_GUIDE.md
 * Represents a single WHERE condition
 */
@Data
public class ConditionDto {
    private String fieldName;
    private String operator;           // EQUALS, IN, LIKE, GREATER_THAN, etc.
    private String fieldValue;
    private Boolean isParameter;       // true if should become :recon_date
    private String logicalOperator;    // AND/OR
    private Integer conditionOrder;
}
