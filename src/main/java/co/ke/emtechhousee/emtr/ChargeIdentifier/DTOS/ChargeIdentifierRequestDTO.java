package co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Enum.ChargeIdentificationType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class ChargeIdentifierRequestDTO {

    private Long glMaintenanceId;
    private SourceType sourceType;
    private ChargeIdentificationType identificationType;
    private Map<String, Object> conditions;
}
