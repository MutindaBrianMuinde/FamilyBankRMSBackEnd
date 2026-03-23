package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;


import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingRuleConfigResponseDto {
    private Long id;
    private String matchingRuleName;
    private String sourceColumn;
    private String destinationColumn;
    private Operator operator;
    private Integer group;
    private String value;
    private BigDecimal tolerance;
    private Integer priority;
    private Boolean status;
    private List<MatchConditionResponseDto> matchConditions;
}


