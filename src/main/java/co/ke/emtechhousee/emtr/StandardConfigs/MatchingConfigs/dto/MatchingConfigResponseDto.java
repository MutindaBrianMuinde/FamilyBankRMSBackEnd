package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
public class MatchingConfigResponseDto {
    private Long id;
    private String matchingConfigName;
    private String sourceA;
    private String sourceB;
    private Long glMaintenanceId;
    private String glMaintenanceName;
    private String glNumber;
    private Boolean status;
 
}