package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface TransactionPairIdentifierRepository extends JpaRepository<TransactionPairIdentifier, Long> {
    List<TransactionPairIdentifier> findByMatchingRuleConfigOrderByPriorityAsc(MatchingRuleConfig rule);

    @Query("""
        SELECT t
        FROM TransactionPairIdentifier t
        WHERE (:id IS NULL OR t.id = :id)
          AND (:operator IS NULL OR t.operator = :operator)
          AND (:sourceColumn IS NULL OR t.sourceColumn = :sourceColumn)
          AND (:destinationColumn IS NULL OR t.destinationColumn = :destinationColumn)
          AND (:matchingConfigRuleId IS NULL OR t.matchingRuleConfig.id = :matchingConfigRuleId)
          AND (
                (:dateFrom IS NULL OR t.createdAt >= :dateFrom)
            AND (:dateTo IS NULL OR t.createdAt <= :dateTo)
          ) ORDER BY t.createdAt
        """)
    Page<TransactionPairIdentifier> search(
            @Param("id") Long id,
            @Param("operator") Operator operator,
            @Param("sourceColumn") String sourceColumn,
            @Param("destinationColumn") String destinationColumn,
            @Param("matchingConfigRuleId") String matchingConfigRuleId,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo,
            Pageable pageable
    );
}
