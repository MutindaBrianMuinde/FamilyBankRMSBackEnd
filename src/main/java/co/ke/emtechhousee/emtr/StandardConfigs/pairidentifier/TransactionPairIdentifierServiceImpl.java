package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.services.MatchingRuleConfigService;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records.PairIdentifieRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records.PairIdentifierSearchResponseDTO;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Service
@RequiredArgsConstructor
public class TransactionPairIdentifierServiceImpl implements TransactionPairIdentifierService {
    private final TransactionPairIdentifierRepository transactionPairIdentifierRepository;
    private final MatchingRuleConfigService matchingRuleConfigService;

    @Override
    public String createPairIdentifier(PairIdentifieRequestDTO pairIdentifieRequestDTO) {
        var matchingRuleConfig = matchingRuleConfigService.getByIdInternal(pairIdentifieRequestDTO.matchingRuleConfigId());
        transactionPairIdentifierRepository.save(PairIdentifieRequestDTO.toTransactionPairIdentifier(pairIdentifieRequestDTO, matchingRuleConfig));
        return "Success";
    }

    @Override
    public String update(PairIdentifieRequestDTO pairIdentifieRequestDTO) {
        var transactionPair=transactionPairIdentifierRepository.findById(pairIdentifieRequestDTO.id()).orElseThrow(()->new ResourceNotFoundException("Pair not found"));
        var matchingRuleConfig = matchingRuleConfigService.getByIdInternal(pairIdentifieRequestDTO.matchingRuleConfigId());

        transactionPair.setOperator(pairIdentifieRequestDTO.operator());
        transactionPair.setSourceColumn(pairIdentifieRequestDTO.sourceColumn());
        transactionPair.setDestinationColumn(pairIdentifieRequestDTO.destinationColumn());
        transactionPair.setMatchingRuleConfig(matchingRuleConfig);
        transactionPair.setUpdatedAt(LocalDateTime.now());
        transactionPairIdentifierRepository.save(transactionPair);

        return "Updated Successfully";
    }

    @Override
    public PairIdentifieRequestDTO getById(Long id) {
        var tp=transactionPairIdentifierRepository.findById(id).orElseThrow(()->new ResourceNotFoundException("Pair not found"));
        var matchingRuleConfig = matchingRuleConfigService.getByIdInternal(tp.getMatchingRuleConfig().getId());

        return PairIdentifieRequestDTO.toResponse(tp, matchingRuleConfig);
    }

    @Override
    public PairIdentifierSearchResponseDTO searchPairIdentifiers( Operator operator, String sourceColumn, String destinationColumn, Long matchingConfigRuleId, LocalDate dateFrom, LocalDate dateTo, Pageable pageable) {
        transactionPairIdentifierRepository.search(operator,sourceColumn,destinationColumn,matchingConfigRuleId,dateFrom==null?null:dateFrom.atStartOfDay(),dateTo==null?null:dateTo.atTime(LocalTime.MAX), pageable);
        return null;
    }
}
