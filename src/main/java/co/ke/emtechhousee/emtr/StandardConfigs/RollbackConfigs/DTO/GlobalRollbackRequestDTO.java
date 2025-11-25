package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GlobalRollbackRequestDTO {
    private Long id;
    private Long glMaintenanceId;
    private LocalDate reconDate;
    private String requestStatus;
    private String processingStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
}