package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
@Repository

public interface TransactionPairIdentifierRepository extends JpaRepository<TransactionPairIdentifier, Long> {
    @Query("""
        SELECT t
        FROM TransactionPairIdentifier t
        WHERE (:operator IS NULL OR t.operator = :operator)
          AND (:sourceColumn IS NULL OR t.sourceColumn = :sourceColumn)
          AND (:destinationColumn IS NULL OR t.destinationColumn = :destinationColumn)
          AND (:matchingConfigRuleId IS NULL OR t.matchingRuleConfig.id = :matchingConfigRuleId)
          AND (
                (:dateFrom IS NULL OR t.createdAt >= :dateFrom)
            AND (:dateTo IS NULL OR t.createdAt <= :dateTo)
          ) ORDER BY t.createdAt
        """)
    Page<TransactionPairIdentifier> search(
            @Param("operator") Operator operator,
            @Param("sourceColumn") String sourceColumn,
            @Param("destinationColumn") String destinationColumn,
            @Param("matchingConfigRuleId") Long matchingConfigRuleId,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo,
            Pageable pageable
    );

}
