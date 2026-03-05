package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;


import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
public class MatchingRuleConfigRequestDto {
    
    private String matchingRuleName;
    private String sourceColumn;
    private String destinationColumn;
    private Operator operator;
    private String value;
    private Integer group;
    private BigDecimal tolerance;
    private Integer priority;
    @Valid
    List<MatchingConditionRequestDto> matchConditions;
}
