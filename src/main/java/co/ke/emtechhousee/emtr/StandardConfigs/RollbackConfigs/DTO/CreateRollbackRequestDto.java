package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO;

import lombok.Data;
import java.time.LocalDate;

@Data
public class CreateRollbackRequestDto {
    private Long glMaintenanceId;
    private LocalDate reconDate;
    private String reason;
}