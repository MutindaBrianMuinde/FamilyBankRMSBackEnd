package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

// Request DTO for creating new matching rule config
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingRuleConfigRequestDto {
    private Long matchingConfigId;
    private String matchingRuleName;
    private String sourceColumn;
    private String destinationColumn;
    private String matchingConfigName;
    private Operator operator;
    private BigDecimal tolerance;
    private Integer priority;
    private Boolean status;
}