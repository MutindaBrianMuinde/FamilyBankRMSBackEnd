package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.TransactionPairIdentifier;

public record PairIdentifieRequestDTO (
         Long id,

         Operator operator,

         String sourceColumn,

         String destinationColumn,

         Long matchingRuleConfigId
){
    public static TransactionPairIdentifier toTransactionPairIdentifier(PairIdentifieRequestDTO pairIdentifieRequestDTO, MatchingRuleConfig matchingRuleConfig) {
        return TransactionPairIdentifier.builder()
                .matchingRuleConfig(matchingRuleConfig)
                .operator(pairIdentifieRequestDTO.operator)
                .sourceColumn(pairIdentifieRequestDTO.sourceColumn)
                .destinationColumn(pairIdentifieRequestDTO.destinationColumn).build();
    }

    public static PairIdentifieRequestDTO toResponse(TransactionPairIdentifier identifierEntity, MatchingRuleConfig matchingRuleConfig) {
        return new PairIdentifieRequestDTO(identifierEntity.getId(),
                identifierEntity.getOperator(),
                identifierEntity.getSourceColumn(),
                identifierEntity.getDestinationColumn(),
                identifierEntity.getMatchingRuleConfig().getId());
    }
}
