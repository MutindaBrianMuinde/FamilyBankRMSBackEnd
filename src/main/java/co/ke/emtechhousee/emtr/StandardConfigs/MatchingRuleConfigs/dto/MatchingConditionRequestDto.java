package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.LogicalOperator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchConditionOperator;
import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MatchingConditionRequestDto {

        // null on create, present on update to identify existing condition
        private Long id;

        @NotNull(message = "Applied to (SOURCE or DESTINATION) is required")
        private SourceType appliedTo;

        @NotNull(message = "applyToSpecificColumn must be specified")
        private Boolean applyToSpecificColumn;

        // required only when applyToSpecificColumn = true
        private String columnName;

        @NotNull(message = "Operator is required")
        private MatchConditionOperator operator;

        // required for all operators except IS_EMPTY
        private String conditionValue;

        private LogicalOperator logicalOperator;

        @NotNull(message = "Sequence order is required")
        private Integer sequenceOrder;

        private Boolean status;

        @JsonSetter("logicalOperator")
        public void setLogicalOperator(String value) {
                if (value == null || value.isBlank()) {
                        this.logicalOperator = null;
                } else {
                        this.logicalOperator = LogicalOperator.valueOf(value.trim().toUpperCase());
                }
        }
}