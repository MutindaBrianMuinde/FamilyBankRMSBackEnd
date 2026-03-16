package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.LogicalOperator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchConditionOperator;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class MatchConditionResponseDto {
    private Long id;
    private Long matchingRuleConfigId;
    private String matchingRuleName;
    private SourceType appliedTo;
    private Boolean applyToSpecificColumn;
    private String columnName;
    private MatchConditionOperator operator;
    private String conditionValue;
    private LogicalOperator logicalOperator;
    private Boolean status;
    private Integer sequenceOrder;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
}
