package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.VerificationAction;
import lombok.Data;

@Data
public class VerifyRollbackRequestDto {
    private Long entityId;
    private VerificationAction action;
    private String remarks;
}