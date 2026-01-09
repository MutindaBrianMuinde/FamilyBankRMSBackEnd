package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO;

import lombok.Data;
import java.time.LocalDate;
import java.util.List;

@Data
public class CreateRollbackRequestDto {
    private List<Long> glMaintenanceId;
    private LocalDate reconDate;
    private String reason;
}