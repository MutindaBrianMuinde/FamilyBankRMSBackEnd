package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
class MatchingRuleConfigResponseDTO {
    private Long id;
    private Long matchingConfigId;
    private String matchingConfigName;
    private String matchingRuleName;
    private List<String> sourceAColumns;
    private List<String> sourceBColumns;
    private BigDecimal tolerance;
    private Integer priority;
    private Boolean status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
}