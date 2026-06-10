package co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.VerificationAction;
import lombok.Data;

@Data
public class VerifyRollbackRequestDto {
    private Long entityId;
    private VerificationAction action;
    private String remarks;
    private Long moduleTypeId;
}