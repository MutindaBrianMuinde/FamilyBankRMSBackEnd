package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingRuleConfigResponseDto{
    private Long id;
    private Long matchingConfigId;
    private String matchingRuleName;
    private String matchingConfigName;
    private String sourceColumn;
    private String destinationColumn;
    private Operator operator;
    private BigDecimal tolerance;
    private Integer priority;
    private Boolean status;

}