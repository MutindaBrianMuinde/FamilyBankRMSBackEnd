package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

// Request DTO
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingRuleConfigRequestDTO {
    private Long matchingConfigId;
    private String matchingRuleName;
    private List<String> sourceAColumns;
    private List<String> sourceBColumns;
    private BigDecimal tolerance;
    private Integer priority;
    private Boolean status;
}