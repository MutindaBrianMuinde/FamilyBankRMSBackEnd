package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records.PairIdentifieRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records.PairIdentifierSearchResponseDTO;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

@Service
public interface TransactionPairIdentifierService {

    String createPairIdentifier(PairIdentifieRequestDTO pairIdentifieRequestDTO);

    String update(PairIdentifieRequestDTO pairIdentifieRequestDTO);

    PairIdentifieRequestDTO getById(Long id);


    PairIdentifierSearchResponseDTO searchPairIdentifiers(Long id, Operator operator, String sourceColumn, String destinationColumn, String matchingConfigRuleId, LocalDate dateFrom, LocalDate dateTo, Pageable pageable);
}
