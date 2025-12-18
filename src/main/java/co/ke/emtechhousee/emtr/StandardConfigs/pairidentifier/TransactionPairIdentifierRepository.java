package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionPairIdentifierRepository extends JpaRepository<TransactionPairIdentifier, Long> {
    List<TransactionPairIdentifier> findByMatchingRuleConfigOrderByPriorityAsc(MatchingRuleConfig rule);
}
