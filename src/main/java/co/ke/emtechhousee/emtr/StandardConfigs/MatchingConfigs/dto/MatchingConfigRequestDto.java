package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import lombok.Data;

@Data
public class MatchingConfigRequestDto {
    private String matchingConfigName;
    private Long moduleTypeId;
    private Boolean status;
}