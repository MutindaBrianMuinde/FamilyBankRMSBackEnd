package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierUpdateDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.Data;
import java.util.List;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigUpdateRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.TransactionPairIdentifierUpdateRequest;

@Data
public class MatchingConfigUpdateRequest {

    private String matchingConfigName;
    private Boolean status;
    private List<MatchingRuleConfigUpdateRequest> rules;
    private List<TransactionPairIdentifierUpdateRequest> pairIdentifiers;
    private List<ChargeIdentifierUpdateDTO> chargeIdentifiers;
    private DuplicateKeyUpdateRequest duplicateKeys;
    private Long moduleTypeId;
}
