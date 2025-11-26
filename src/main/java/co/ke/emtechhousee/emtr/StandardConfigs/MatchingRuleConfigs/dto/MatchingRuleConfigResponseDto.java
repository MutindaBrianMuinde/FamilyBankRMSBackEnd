package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;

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
    private Long matchingConfigId;
    private String matchingConfigName;
    private String matchingRuleName;
    private List<String> sourceColumns;
    private List<String> destinationColumns;
    private List<String> sourceColumnsTranType;
    private List<String> destinationColumnsTranType;
    private BigDecimal tolerance;
    private Integer priority;
    private Boolean status;
}


