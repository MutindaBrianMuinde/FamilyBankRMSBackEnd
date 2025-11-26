package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import lombok.Data;

@Data
public class MatchingConfigResponseDto {
    private Long id;
    private String matchingConfigName;
    private Long moduleTypeId;
    private String moduleName;
    private Boolean status;
 
}