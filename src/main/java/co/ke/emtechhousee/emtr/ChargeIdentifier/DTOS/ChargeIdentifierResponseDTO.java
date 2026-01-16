package co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Enum.ChargeIdentificationType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ChargeIdentifierResponseDTO {

    private Long id;
    private Long glMaintenanceId;
    private SourceType sourceType;
    private ChargeIdentificationType identificationType;
    private String conditions;
}