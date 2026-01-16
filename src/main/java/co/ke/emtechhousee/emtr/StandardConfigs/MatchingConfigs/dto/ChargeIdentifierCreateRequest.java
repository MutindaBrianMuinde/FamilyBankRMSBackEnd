package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Enum.ChargeIdentificationType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import lombok.Data;

@Data
public class ChargeIdentifierCreateRequest {

    private Long glMaintenanceId;

    private SourceType sourceType;

    private ChargeIdentificationType identificationType;

    private String conditions;
}