package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ManualExecution.DTO.TransactionPairResponseDTO;
import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchStatus;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface TransactionsRepository extends JpaRepository<Transactions, Long> {
    @Modifying
    @Query("""
            DELETE FROM Transactions t
            WHERE t.glMaintenance.id >= :glId
            AND t.reconDate >= :startOfDay
            AND t.reconDate < :nextDay
            """)
    void deleteByGlMaintenanceIdAndReconDate(Long glId,
                                             Date startOfDay,
                                             Date nextDay);


    @Query("""
            SELECT DISTINCT t FROM Transactions t
            LEFT JOIN FETCH t.outstandingTrackers
            WHERE t.moduleTypeId = :moduleTypeId
            AND t.status IN :statuses
            AND t.matchDate IS NULL
            AND (
                t.reconDate < :processingDate
                OR (
                    t.reconDate = :processingDate
                    AND t.session.sessionOrder < :currentSessionOrder
                )
            )
            """)
    @QueryHints({
            @QueryHint(name = "org.hibernate.fetchSize", value = "1000"),
            @QueryHint(name = "org.hibernate.flushMode", value = "COMMIT"),
            @QueryHint(name = "org.hibernate.cacheable", value = "false")
    })
    List<Transactions> findOutstandingItemsByModuleAndStatusesAndSession(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("statuses") List<String> statuses,
            @Param("processingDate") Date processingDate,
            @Param("currentSessionOrder") Integer currentSessionOrder
    );

    @Query("""
            SELECT DISTINCT t FROM Transactions t
            LEFT JOIN FETCH t.outstandingTrackers
            WHERE t.moduleTypeId = :moduleTypeId
            AND t.reconDate < :processingDate
            AND t.status IN :statuses
            AND t.matchDate IS NULL
            AND t.session IS NULL
            """)
    @QueryHints({
            @QueryHint(name = "org.hibernate.fetchSize", value = "1000"),
            @QueryHint(name = "org.hibernate.flushMode", value = "COMMIT"),
            @QueryHint(name = "org.hibernate.cacheable", value = "false")
    })
    List<Transactions> findOutstandingItemsByModuleAndStatuses(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("statuses") List<String> statuses,
            @Param("processingDate") Date processingDate
    );


    @Query("""
            SELECT DISTINCT t FROM Transactions t
            LEFT JOIN FETCH t.creditAmortizationTrackers
            WHERE t.moduleTypeId = :moduleTypeId
            AND t.reconDate < :processingDate
            AND t.status IN :statuses
            AND t.matchDate IS NULL
            AND t.session IS NULL
            """)
    @QueryHints({
            @QueryHint(name = "org.hibernate.fetchSize", value = "1000"),
            @QueryHint(name = "org.hibernate.flushMode", value = "COMMIT"),
            @QueryHint(name = "org.hibernate.cacheable", value = "false")
    })
    List<Transactions> findOutstandingItemsByModuleAndStatusesForCreditAmortization(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("statuses") List<String> statuses,
            @Param("processingDate") Date processingDate
    );


    @Query("SELECT t FROM Transactions t WHERE t.id IN :ids")
    @QueryHints(@QueryHint(name = "org.hibernate.fetchSize", value = "1000"))
    List<Transactions> findAllById(@Param("ids") List<Long> ids);

    @Query("""
                SELECT DISTINCT t FROM Transactions t
                JOIN FETCH t.glMaintenance
                LEFT JOIN FETCH t.session
                LEFT JOIN FETCH t.outstandingTrackers
                WHERE t.glMaintenance.id IN :glIds
                AND t.status IN :statuses
            """)
    List<Transactions> findByGlMaintenance_IdInAndStatusIn(
            @Param("glIds") Set<Long> glIds,
            @Param("statuses") List<String> statuses
    );

    List<Transactions> findByGlMaintenance(GlMaintenance glMaintenance);
    Page<Transactions> findByGlMaintenance(GlMaintenance glMaintenance,Pageable pageable);
    Page<Transactions> findByGlMaintenanceAndProcessedDate(GlMaintenance glMaintenance, Date processingDate, Pageable pageable);

    Page<Transactions> findByGlMaintenanceAndLastCheckedDate(GlMaintenance glMaintenance, Date lastCheckedDate,Pageable pageable);

    @Query("SELECT DISTINCT t.glMaintenance.moduleType FROM Transactions t WHERE t.glMaintenance IS NOT NULL")
    List<ModuleType> findDistinctModuleTypes();


    @Query("""
            SELECT new co.ke.emtechhousee.emtr.ManualExecution.DTO.TransactionPairResponseDTO(
                t.id,
            
                t.rrn,
                t.tranParticular,
                t.tranType,
                CAST(t.tranAmount AS string),
            
                c.rrn,
                c.tranParticular,
                c.tranType,
                CAST(c.tranAmount AS string),
            
                CAST(t.manualMatchStatus AS string),
                t.manualMatchReason,
                CAST(t.manualMatchAction AS string),
                t.manualMatchRequestedBy,
                t.manualMatchReviewedBy,
                CAST(t.correspondingManualMatchTransactionId AS string),
                CAST(t.manualMatchRequestedAt AS string),
                CAST(t.manualMatchReviewedAt AS string),
            
                CAST(t.reconDate AS string)
            )
            FROM Transactions t
            LEFT JOIN Transactions c
                ON c.id = t.correspondingManualMatchTransactionId
            JOIN t.glMaintenance gm
            WHERE t.manualMatchStatus = :status
            AND (
                    CAST(:reconDate AS timestamp) IS NULL
                    OR t.reconDate = :reconDate
                )
            AND (
                    :glMaintenanceIds IS NULL
                    OR gm.id IN :glMaintenanceIds
                )
            AND (
                    t.correspondingManualMatchTransactionId IS NULL
                    OR t.id < c.id
                )
            """)
    Page<TransactionPairResponseDTO> findManualMatchPairsbyStatus(
            @Param("status") ManualMatchStatus status,
            @Param("reconDate") Date reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
            Pageable pageable
    );

    @Query("""
            SELECT t
            FROM Transactions t
            JOIN FETCH t.glMaintenance gm
            JOIN FETCH t.moduleType mt
            WHERE t.manualMatchStatus = :status
              AND t.manualMatchBatchId IS NOT NULL
              AND (
                    CAST(:reconDate AS timestamp) IS NULL
                    OR t.reconDate = :reconDate
                  )
              AND (
                    :glMaintenanceIds IS NULL
                    OR gm.id IN :glMaintenanceIds
                  )
            ORDER BY t.manualMatchRequestedAt DESC, t.id DESC
            """)
    List<Transactions> findManualMatchTransactionsByStatus(
            @Param("status") ManualMatchStatus status,
            @Param("reconDate") Date reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds
    );

    @Query("""
            SELECT t
            FROM Transactions t
            JOIN FETCH t.glMaintenance gm
            LEFT JOIN FETCH t.moduleType mt
            WHERE t.manualMatchBatchId = :manualMatchBatchId
            ORDER BY t.tranAmount ASC
            """)
    List<Transactions> findByManualMatchBatchIdOrderByTranAmountAsc(@Param("manualMatchBatchId") String manualMatchBatchId);

    @Query("""
                SELECT t
                FROM Transactions t
                WHERE t.uniqueRef IS NOT NULL
                  AND t.uniqueRef <> ''
                  AND t.correspondingRef IS NOT NULL
                  AND t.correspondingRef <> ''
                  AND EXISTS (
                      SELECT c.id
                      FROM Transactions c
                      WHERE c.id <> t.id
                        AND c.uniqueRef = t.correspondingRef
                        AND c.correspondingRef = t.uniqueRef
                  )
                ORDER BY
                  CASE WHEN t.uniqueRef < t.correspondingRef THEN t.uniqueRef ELSE t.correspondingRef END,
                  CASE WHEN t.uniqueRef < t.correspondingRef THEN t.correspondingRef ELSE t.uniqueRef END,
                  t.id
            """)
    Page<Transactions> findMatchesWithRefs(Pageable pageable);

    @Query("""
                SELECT t
                FROM Transactions t
                WHERE t.uniqueRef IS NOT NULL
                  AND t.uniqueRef <> ''
                  AND t.correspondingRef IS NOT NULL
                  AND t.correspondingRef <> ''
                  AND FUNCTION('DATE', t.reconDate) = :reconDate
                  AND EXISTS (
                      SELECT c.id
                      FROM Transactions c
                      WHERE c.id <> t.id
                        AND c.uniqueRef = t.correspondingRef
                        AND c.correspondingRef = t.uniqueRef
                  )
                ORDER BY
                  CASE WHEN t.uniqueRef < t.correspondingRef THEN t.uniqueRef ELSE t.correspondingRef END,
                  CASE WHEN t.uniqueRef < t.correspondingRef THEN t.correspondingRef ELSE t.uniqueRef END,
                  t.id
            """)
    Page<Transactions> findMatchesWithRefsByReconDate(
            @Param("reconDate") Date reconDate,
            Pageable pageable
    );

    @Query("""
                SELECT t
                FROM Transactions t
                JOIN t.glMaintenance gm
                WHERE t.uniqueRef IS NOT NULL
                  AND t.uniqueRef <> ''
                  AND t.correspondingRef IS NOT NULL
                  AND t.correspondingRef <> ''
                  AND gm.id IN :glMaintenanceIds
                  AND EXISTS (
                      SELECT c.id
                      FROM Transactions c
                      WHERE c.id <> t.id
                        AND c.uniqueRef = t.correspondingRef
                        AND c.correspondingRef = t.uniqueRef
                  )
                ORDER BY
                  CASE WHEN t.uniqueRef < t.correspondingRef THEN t.uniqueRef ELSE t.correspondingRef END,
                  CASE WHEN t.uniqueRef < t.correspondingRef THEN t.correspondingRef ELSE t.uniqueRef END,
                  t.id
            """)
    Page<Transactions> findMatchesWithRefsByGlMaintenanceIds(
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
            Pageable pageable
    );

    @Query("""
                SELECT t
                FROM Transactions t
                JOIN t.glMaintenance gm
                WHERE t.uniqueRef IS NOT NULL
                  AND t.uniqueRef <> ''
                  AND t.correspondingRef IS NOT NULL
                  AND t.correspondingRef <> ''
                  AND FUNCTION('DATE', t.reconDate) = :reconDate
                  AND gm.id IN :glMaintenanceIds
                  AND EXISTS (
                      SELECT c.id
                      FROM Transactions c
                      WHERE c.id <> t.id
                        AND c.uniqueRef = t.correspondingRef
                        AND c.correspondingRef = t.uniqueRef
                  )
                ORDER BY
                  CASE WHEN t.uniqueRef < t.correspondingRef THEN t.uniqueRef ELSE t.correspondingRef END,
                  CASE WHEN t.uniqueRef < t.correspondingRef THEN t.correspondingRef ELSE t.uniqueRef END,
                  t.id
            """)
    Page<Transactions> findMatchesWithRefsByReconDateAndGlMaintenanceIds(
            @Param("reconDate") Date reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
            Pageable pageable
    );


    @Query("""
                SELECT COALESCE(
                    SUM(
                        CASE
                            WHEN t.tranType = 'D' THEN -t.tranAmount
                            ELSE t.tranAmount
                        END
                    ), 0
                )
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate <= :reconDate
                  AND t.source = :sourceType
            """)
    Double sumTranAmountByStatusIgnoreCase(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType
    );

    @Query("""
                SELECT COALESCE(
                    SUM(
                        CASE
                            WHEN t.tranType = 'D' THEN -t.tranAmount
                            ELSE t.tranAmount
                        END
                    ), 0
                )
                FROM Transactions t
                LEFT JOIN t.session ts
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.source = :sourceType
                  AND (
                        t.reconDate < :reconDate
                        OR (
                            t.reconDate = :reconDate
                            AND (
                                ts IS NULL
                                OR ts.sessionOrder <= (
                                    SELECT ms.sessionOrder
                                    FROM ModuleSession ms
                                    WHERE ms.id = :sessionId
                                )
                            )
                        )
                  )
            """)
    Double sumTranAmountByStatusIgnoreCaseAndSession(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType,
            @Param("sessionId") Long sessionId
    );

    @Query("""
                SELECT COALESCE(SUM(t.tranAmount), 0)
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate = :reconDate
                  AND t.source = :sourceType
            """)
    Double sumTranAmountByStatusAndSource(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType
    );

    @Query("""
                SELECT COALESCE(SUM(t.tranAmount), 0)
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate = :reconDate
                  AND t.source = :sourceType
                  AND t.session.id = :sessionId
            """)
    Double sumTranAmountByStatusAndSourceAndSession(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType,
            @Param("sessionId") Long sessionId
    );


    @Query("""
                SELECT COALESCE(SUM(t.tranAmount), 0)
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate = :reconDate
            """)
    Double sumTranAmountByStatus(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate
    );

    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate = :reconDate
                  AND t.source = :sourceType
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndDateAndSource(String status, GlMaintenance glMaintenance, Date reconDate, SourceType sourceType);
    @Query("""
    SELECT t
    FROM Transactions t
    WHERE LOWER(t.status) = LOWER(:status)
      AND t.glMaintenance = :glMaintenance
      AND (
            (CAST(:startDate AS date) IS NULL AND t.reconDate = :reconDate)
            OR
            (t.reconDate BETWEEN :startDate AND :reconDate)
          )
      AND t.source = :sourceType
""")
    List<Transactions> findByStatusIgnoreCaseAndGlAndReconDateBetweenAndSource(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("startDate") Date startDate,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType
    );
    // Source-agnostic: matched pairs carry the same RRN on both their source and destination
    // rows, so a Charge-basis lookup (which dedupes by RRN) needs both sides, not just one.
    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate = :reconDate
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndReconDate(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate
    );

    // A carried-forward outstanding record keeps its original reconDate even once matched, so
    // a "Match" Charge Basis lookup — "what matched as of this run" — has to key off matchDate
    // (stamped with the processing date on every match) instead of reconDate.
    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.matchDate <= :matchDate
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndMatchDate(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("matchDate") Date matchDate
    );

    // Credit amortization: every credit ever matched against a debit is stamped Movement
    // with matchDate = the day it was applied and correspondingRef = the debit's id (see
    // CreditService) — this fetches all of them for a GL within a date range in one query,
    // so the movement-history report can group them by correspondingRef in Java instead of
    // querying per-debit.
    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.matchDate BETWEEN :startDate AND :endDate
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndMatchDateBetween(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate
    );

    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.matchDate BETWEEN :startDate AND :endDate
                  AND t.session.id = :sessionId
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndMatchDateBetweenAndSession(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("sessionId") Long sessionId
    );

    @Query("""
                SELECT t FROM Transactions t
                WHERE t.glMaintenance = :glMaintenance
                  AND UPPER(t.tranType) LIKE CONCAT('%', :tranType, '%')
                  AND (
                        t.status <> :resolvedStatus
                        OR (t.status = :resolvedStatus AND t.matchDate BETWEEN :startDate AND :endDate)
                      )
                ORDER BY t.reconDate
            """)
    List<Transactions> findAmortizedDebitsRelevantToRange(
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("tranType") String tranType,
            @Param("resolvedStatus") String resolvedStatus,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate
    );

    @Query("""
                SELECT t FROM Transactions t
                WHERE t.glMaintenance = :glMaintenance
                  AND UPPER(t.tranType) LIKE CONCAT('%', :tranType, '%')
                  AND t.session.id = :sessionId
                  AND (
                        t.status <> :resolvedStatus
                        OR (t.status = :resolvedStatus AND t.matchDate BETWEEN :startDate AND :endDate)
                      )
                ORDER BY t.reconDate
            """)
    List<Transactions> findAmortizedDebitsRelevantToRangeAndSession(
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("tranType") String tranType,
            @Param("resolvedStatus") String resolvedStatus,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("sessionId") Long sessionId
    );

    @Query("""
                SELECT t FROM Transactions t
                WHERE t.glMaintenance = :glMaintenance
                  AND t.source = :sourceType
                  AND UPPER(t.tranType) LIKE CONCAT('%', :tranType, '%')
                  AND t.status <> :resolvedStatus
                  AND t.status <> :movementStatus
                  AND NOT EXISTS (
                        SELECT 1 FROM CreditAmortizationMovement m
                        WHERE m.debitRef = t.uniqueRef
                      )
                ORDER BY t.reconDate
            """)
    List<Transactions> findDebitsWithNoMovement(
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("sourceType") SourceType sourceType,
            @Param("tranType") String tranType,
            @Param("resolvedStatus") String resolvedStatus,
            @Param("movementStatus") String movementStatus
    );

    @Query("""
                SELECT t FROM Transactions t
                WHERE t.glMaintenance = :glMaintenance
                  AND t.source = :sourceType
                  AND UPPER(t.tranType) LIKE CONCAT('%', :tranType, '%')
                  AND t.status <> :resolvedStatus
                  AND t.status <> :movementStatus
                  AND t.session.id = :sessionId
                  AND NOT EXISTS (
                        SELECT 1 FROM CreditAmortizationMovement m
                        WHERE m.debitRef = t.uniqueRef
                      )
                ORDER BY t.reconDate
            """)
    List<Transactions> findDebitsWithNoMovementAndSession(
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("sourceType") SourceType sourceType,
            @Param("tranType") String tranType,
            @Param("resolvedStatus") String resolvedStatus,
            @Param("movementStatus") String movementStatus,
            @Param("sessionId") Long sessionId
    );

    List<Transactions> findByUniqueRefInAndGlMaintenance(List<String> uniqueRefs, GlMaintenance glMaintenance);

    Optional<Transactions> findByUniqueRefAndGlMaintenance(String uniqueRef, GlMaintenance glMaintenance);

    List<Transactions> findByGlMaintenanceInAndTranTypeAndReconDateLessThanEqualOrderByReconDateAsc(
            List<GlMaintenance> glMaintenances, String tranType, Date reconDate);

    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate = :reconDate
                  AND t.source = :sourceType
                  AND t.manualMatchAction='MATCH'
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndReconDateAndSource(String status, GlMaintenance glMaintenance, Date reconDate, SourceType sourceType);

    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate = :reconDate
                  AND t.source = :sourceType
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndReconDateDateAndSource(String status, GlMaintenance glMaintenance, Date reconDate, SourceType sourceType);
    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.lastCheckedDate = :lastCheckedDate
                  AND t.source = :sourceType
                  AND t.manualMatchAction !='MATCH'
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndLastCheckedDateAndSource(String status, GlMaintenance glMaintenance, Date lastCheckedDate, SourceType sourceType);


    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate = :reconDate
                  AND t.source = :sourceType
                  AND t.session.id = :sessionId
               
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlAndDateAndSourceAndSession(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType,
            @Param("sessionId") Long sessionId
    );

    List<Transactions> findByGlMaintenanceAndReconDateAndSource(
            GlMaintenance glMaintenance,
            Date reconDate,
            SourceType sourceType
    );

    List<Transactions> findByGlMaintenanceAndReconDateAndSourceAndSessionId(
            GlMaintenance glMaintenance,
            Date reconDate,
            SourceType sourceType,
            Long sessionId
    );

    @Query("""
                SELECT t
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.reconDate <= :reconDate
                  AND t.source = :sourceType
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlUpToDateAndSource(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType
    );

    @Query("""
                SELECT t
                FROM Transactions t
                LEFT JOIN t.session ts
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.glMaintenance = :glMaintenance
                  AND t.source = :sourceType
                  AND (
                        t.reconDate < :reconDate
                        OR (
                            t.reconDate = :reconDate
                            AND (
                                ts IS NULL
                                OR ts.sessionOrder <= (
                                    SELECT ms.sessionOrder
                                    FROM ModuleSession ms
                                    WHERE ms.id = :sessionId
                                )
                            )
                        )
                  )
            """)
    List<Transactions> findByStatusIgnoreCaseAndGlUpToDateAndSourceAndSession(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType,
            @Param("sessionId") Long sessionId
    );

    @Query("""
        SELECT t
        FROM Transactions t
        WHERE t.glMaintenance.id IN :glIds
          AND t.source = 'BRIDGE'
          AND (t.bridgeUsedFlag = false OR t.bridgeUsedFlag IS NULL)
        """)
    List<Transactions> findUnusedBridgeRecordsByGlId(@Param("glIds") List<Long> glIds);

    @Query("""
                SELECT t.rrn
                FROM Transactions t
                WHERE LOWER(t.status) = LOWER(:status)
                  AND t.source = :sourceType
                  AND t.reconDate = :reconDate
                  AND t.glMaintenance.id = :glId
            """)
    List<String> findRrnsByStatusAndSourceAndReconDateAndGl(
            @Param("status") String status,
            @Param("sourceType") SourceType sourceType,
            @Param("reconDate") Date reconDate,
            @Param("glId") Long glId
    );

    @Query("""
            SELECT t
            FROM Transactions t
            WHERE t.status IN :statuses
            AND t.rrn IN :rrns
            AND t.reconDate = :reconDate
            AND t.glMaintenance.id = :glId
            AND t.source = :sourceType
            """)
    List<Transactions> findTransactionsByStatusRrnReconDateAndGl(
            @Param("statuses") List<String> statuses,
            @Param("rrns") List<String> rrns,
            @Param("reconDate") Date reconDate,
            @Param("glId") Long glId,
            @Param("sourceType") SourceType sourceType
    );

    @Query("""
            SELECT t
            FROM Transactions t
            WHERE t.status IN :statuses
            AND t.rrn IN :rrns
            AND t.reconDate = :reconDate
            AND t.glMaintenance.id = :glId
            AND t.source = :sourceType
            AND t.session.id = :sessionId
            """)
    List<Transactions> findTransactionsByStatusRrnReconDateAndGlAndSession(
            @Param("statuses") List<String> statuses,
            @Param("rrns") List<String> rrns,
            @Param("reconDate") Date reconDate,
            @Param("glId") Long glId,
            @Param("sourceType") SourceType sourceType,
            @Param("sessionId") Long sessionId
    );

    @Query("""
            SELECT t
            FROM Transactions t
            WHERE t.status IN :statuses
            AND t.rrn IN :rrns
            AND t.reconDate <= :reconDate
            AND t.glMaintenance.id = :glId
            AND t.source = :sourceType
            """)
    List<Transactions> findTransactionsByStatusRrnUpToReconDateAndGl(
            @Param("statuses") List<String> statuses,
            @Param("rrns") List<String> rrns,
            @Param("reconDate") Date reconDate,
            @Param("glId") Long glId,
            @Param("sourceType") SourceType sourceType
    );

    @Query("""
            SELECT t
            FROM Transactions t
            LEFT JOIN t.session ts
            WHERE t.status IN :statuses
            AND t.rrn IN :rrns
            AND t.glMaintenance.id = :glId
            AND t.source = :sourceType
            AND (
                  t.reconDate < :reconDate
                  OR (
                      t.reconDate = :reconDate
                      AND (
                          ts IS NULL
                          OR ts.sessionOrder <= (
                              SELECT ms.sessionOrder
                              FROM ModuleSession ms
                              WHERE ms.id = :sessionId
                          )
                      )
                  )
            )
            """)
    List<Transactions> findTransactionsByStatusRrnUpToReconDateAndGlAndSession(
            @Param("statuses") List<String> statuses,
            @Param("rrns") List<String> rrns,
            @Param("reconDate") Date reconDate,
            @Param("glId") Long glId,
            @Param("sourceType") SourceType sourceType,
            @Param("sessionId") Long sessionId
    );


    @Query("""
    SELECT COALESCE(
        SUM(
            CASE
                WHEN t.tranType = 'D' THEN -t.tranAmount
                ELSE t.tranAmount
            END
        ), 0
    )
    FROM Transactions t
    WHERE t.glMaintenance = :glMaintenance
      AND t.source = :sourceType
      AND EXISTS (
            SELECT 1
            FROM t.outstandingTrackers ot
            WHERE ot.firstSeenDate <= :reconDate
              AND ot.lastSeenDate >= :reconDate
              AND (
                    :status IS NULL
                    OR UPPER(:status) = 'ALL'
                    OR :status = '*'
                    OR UPPER(ot.status) = UPPER(:status)
              )
      )
""")
    Double sumTranAmountByOutstandingStatusAtReconDate(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType
    );

    @Query("""
    SELECT COALESCE(
        SUM(
            CASE
                WHEN t.tranType = 'D' THEN -t.tranAmount
                ELSE t.tranAmount
            END
        ), 0
    )
    FROM Transactions t
    WHERE t.glMaintenance = :glMaintenance
      AND t.source = :sourceType
      AND EXISTS (
            SELECT 1
            FROM t.outstandingTrackers ot
            WHERE
                (
                    ot.firstSeenDate < :reconDate
                    OR (
                        ot.firstSeenDate = :reconDate
                        AND (
                            :sessionId IS NULL
                            OR ot.firstSeenSessionId <= :sessionId
                        )
                    )
                )
                AND
                (
                    ot.lastSeenDate > :reconDate
                    OR (
                        ot.lastSeenDate = :reconDate
                        AND (
                            :sessionId IS NULL
                            OR ot.lastSeenSessionId >= :sessionId
                        )
                    )
                )
                AND (
                    :status IS NULL
                    OR UPPER(:status) = 'ALL'
                    OR :status = '*'
                    OR UPPER(ot.status) = UPPER(:status)
                )
      )
    """)
        Double sumTranAmountByOutstandingStatusAtReconDateAndSession(
                @Param("status") String status,
                @Param("glMaintenance") GlMaintenance glMaintenance,
                @Param("reconDate") Date reconDate,
                @Param("sourceType") SourceType sourceType,
                @Param("sessionId") Long sessionId
        );

    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    WHERE t.glMaintenance = :glMaintenance
      AND t.source = :sourceType
      AND EXISTS (
            SELECT 1
            FROM t.outstandingTrackers ot
            WHERE ot.firstSeenDate <= :reconDate
              AND ot.lastSeenDate >= :reconDate
              AND (
                    :status IS NULL
                    OR UPPER(:status) = 'ALL'
                    OR :status = '*'
                    OR UPPER(ot.status) = UPPER(:status)
              )
          )
    """)
    List<Transactions> findByOutstandingStatusAtReconDateAndSource(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType
    );

    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    WHERE t.glMaintenance = :glMaintenance
      AND t.source = :sourceType
      AND EXISTS (
            SELECT 1
            FROM t.creditAmortizationTrackers ot
            WHERE ot.firstSeenDate <= :reconDate
              AND ot.lastSeenDate >= :reconDate
              AND (
                    :status IS NULL
                    OR UPPER(:status) = 'ALL'
                    OR :status = '*'
                    OR UPPER(ot.status) = UPPER(:status)
              )
          )
    """)
    List<Transactions> findByOutstandingStatusAtReconDateAndSourceCreditAmortization(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType
    );

    @Query("""
SELECT DISTINCT t
FROM Transactions t
WHERE t.glMaintenance = :glMaintenance
  AND t.source = :sourceType
  AND EXISTS (
        SELECT 1
        FROM t.outstandingTrackers ot
        WHERE
            (
                ot.firstSeenDate < :reconDate
                OR (
                    ot.firstSeenDate = :reconDate
                    AND (
                        :sessionId IS NULL
                        OR ot.firstSeenSessionId <= :sessionId
                    )
                )
            )
            AND
            (
                ot.lastSeenDate > :reconDate
                OR (
                    ot.lastSeenDate = :reconDate
                    AND (
                        :sessionId IS NULL
                        OR ot.lastSeenSessionId >= :sessionId
                    )
                )
            )
            AND (
                :status IS NULL
                OR UPPER(:status) = 'ALL'
                OR :status = '*'
                OR UPPER(ot.status) = UPPER(:status)
            )
  )
""")
    List<Transactions> findByOutstandingStatusAtReconDateAndSourceAndSession(
            @Param("status") String status,
            @Param("glMaintenance") GlMaintenance glMaintenance,
            @Param("reconDate") Date reconDate,
            @Param("sourceType") SourceType sourceType,
            @Param("sessionId") Long sessionId
    );



    @Modifying
    @Transactional
    @Query(value = """
        DELETE FROM transactions
        WHERE id IN (
            SELECT id FROM transactions
            WHERE gl_maintenance_id = :glMaintenanceId
            AND recon_date BETWEEN :startDate AND :endDate
            LIMIT :batchSize
        )
        """, nativeQuery = true)
    int deleteBatchByGlMaintenanceIdAndReconDateInBatch(
            @Param("glMaintenanceId") Long glMaintenanceId,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("batchSize") int batchSize);


    @Modifying
    @Transactional
    @Query(value = """
        DELETE FROM transactions
        WHERE id IN (
            SELECT id FROM transactions
            WHERE gl_maintenance_id = :glMaintenanceId
            AND recon_date BETWEEN :startDate AND :endDate
            AND session_id = :sessionId
            LIMIT :batchSize
        )
        """, nativeQuery = true)
    int deleteBatchByGlMaintenanceIdAndReconDateAndSessionId(
            @Param("glMaintenanceId") Long glMaintenanceId,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("sessionId") Long sessionId,
            @Param("batchSize") int batchSize);

    Page<Transactions> findByGlMaintenanceAndSessionId(GlMaintenance glMaintenance, Long sessionId, Pageable attr0);
    Page<Transactions> findByGlMaintenanceAndSessionIdAndProcessedDate(GlMaintenance glMaintenance, Long sessionId, Date processDate,Pageable pageable);

    Page<Transactions> findByGlMaintenanceAndSessionIdAndLastCheckedDate(GlMaintenance glMaintenance, Long sessionId, Date lastCheckedDate,Pageable pageable);


    @Query("SELECT t.rrn FROM Transactions t WHERE t.rrn IN :rrns")
    List<String> findExistingRrns(@Param("rrns") List<String> rrns);


    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void deleteAllByGlMaintenance_Id(Long glMaintenanceId);

    Page<Transactions> findByGlMaintenanceAndLastCheckedDateAndLastCheckedSessionId(GlMaintenance glMaintenance, Date lastCheckedDate, Long lastCheckedSessionId,Pageable pageable);

    List<Transactions> findAllByGlMaintenanceAndLastFlagged(GlMaintenance glMaintenance, LocalDate lastFlagged);

    /** Count transactions matched on a given date for a module (resolved today). */
    @Query("SELECT COUNT(t) FROM Transactions t " +
            "WHERE t.glMaintenance.moduleType.id = :moduleId " +
            "AND t.lastCheckedDate = :date " +
            "AND t.status = :status " +
            "AND t.matchDate = :date")
    long countResolvedToday(@Param("moduleId") Long moduleId, @Param("date") Date date, @Param("status") String status);

    /** Count transactions matched on a given date for a module and session (resolved today). */
    @Query("SELECT COUNT(t) FROM Transactions t " +
            "WHERE t.glMaintenance.moduleType.id = :moduleId " +
            "AND t.lastCheckedDate = :date " +
            "AND t.status = :status " +
            "AND t.matchDate = :date " +
            "AND t.lastCheckedSessionId = :sessionId")
    long countResolvedTodayBySession(@Param("moduleId") Long moduleId, @Param("date") Date date, @Param("status") String status, @Param("sessionId") Long sessionId);
}
