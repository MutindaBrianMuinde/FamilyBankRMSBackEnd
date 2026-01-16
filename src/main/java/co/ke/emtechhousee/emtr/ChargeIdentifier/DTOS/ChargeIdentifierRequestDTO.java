package co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Enum.ChargeIdentificationType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import lombok.Data;

import java.util.List;

@Data
public class ChargeIdentifierRequestDTO {

    private Long moduleTypeId;
    private Long glMaintananceId;
    private SourceType sourceType;
    private ChargeIdentificationType identificationType;


    private Integer priority;
    private List<ChargeRuleDTO> rules;

    private String groupBy;
    private String amountField;
}
