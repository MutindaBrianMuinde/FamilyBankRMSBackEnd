package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO;

import lombok.Data;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;

@Data
public class CreateRollbackRequestDto {
    private Long moduleTypeId;
//    private List<Long> glMaintenanceId;
    private LocalDate reconDate;
    private String reason;
//    private Long moduleTypeId;
}