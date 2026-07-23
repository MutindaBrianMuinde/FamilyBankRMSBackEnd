package co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO;

import lombok.Data;
import java.time.LocalDate;

@Data
public class CreateRollbackRequestDto {
    private Long moduleTypeId;
//    private List<Long> glMaintenanceId;
    private LocalDate reconDate;

    private LocalDate startDate;
    private String reason;
    private Long sessionId;
}