package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// Request DTO
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MatchingConfigRequestDTO {
    private String matchingConfigName;
    private String sourceA;
    private String sourceB;
    private Long glMaintenanceId;
    private Boolean status;
}