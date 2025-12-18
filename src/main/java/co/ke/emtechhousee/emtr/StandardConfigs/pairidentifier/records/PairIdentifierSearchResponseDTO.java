package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.TransactionPairIdentifier;

public record PairIdentifierSearchResponseDTO(
         Long id,

         Operator operator,

         String sourceColumn,

         String destinationColumn,

         MatchingRuleConfig matchingRuleConfigId
) {
    public PairIdentifierSearchResponseDTO toResponse(TransactionPairIdentifier identifierEntity, MatchingRuleConfig matchingRuleConfig) {
        return new PairIdentifierSearchResponseDTO(identifierEntity.getId(),
                identifierEntity.getOperator(),
                identifierEntity.getSourceColumn(),
                identifierEntity.getDestinationColumn(),
                identifierEntity.getMatchingRuleConfig());
    }
}
