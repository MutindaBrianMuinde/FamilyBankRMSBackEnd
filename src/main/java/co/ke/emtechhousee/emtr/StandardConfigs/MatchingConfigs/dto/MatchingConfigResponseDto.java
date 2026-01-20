package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;


import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierRequestDTO;
import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigResponseDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.TransactionPairIdentifierResponse;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.DuplicateKeysIdentifier;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;


@Data
public class MatchingConfigResponseDto {
    
    private Long id;
    private String matchingConfigName;
    private Long moduleTypeId;
    private Boolean status;
    private String createdBy;
    private LocalDateTime createdAt;

    private List<MatchingRuleConfigResponseDto> rules;
    private List<TransactionPairIdentifierResponse> pairIdentifiers;
    private DuplicateKeyResponseDTO duplicateKeyResponseDTO;
    private List<ChargeIdentifierResponseDTO> chargeIdentifiers;
}
