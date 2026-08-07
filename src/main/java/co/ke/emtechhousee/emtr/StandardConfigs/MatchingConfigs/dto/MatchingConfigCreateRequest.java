package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;


import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.TransactionPairIdentifierRequest;
import lombok.Data;
import java.util.List;


@Data
public class MatchingConfigCreateRequest {

    private String matchingConfigName;
    private Long moduleTypeId;
    private List<MatchingRuleConfigRequestDto> rules;
    private List<TransactionPairIdentifierRequest> pairIdentifiers;
    private DuplicateKeysRequestDTO duplicateKeys;
    private List<ChargeIdentifierRequestDTO> chargeIdentifiers;
}
