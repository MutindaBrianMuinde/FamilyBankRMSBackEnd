package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

@Repository
public interface DynamicAnalyticsRepository extends JpaRepository<Transactions, Long>, JpaSpecificationExecutor<Transactions> {

    interface BranchRecordCount {
        String getBranchCode();
        Long getRecordCount();
    }


    @Query("""
    SELECT t.branch AS branchCode, COUNT(t) AS recordCount
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.branch IS NOT NULL
      AND TRIM(t.branch) <> ''
      AND EXISTS (
            SELECT 1
            FROM t.outstandingTrackers ot
            WHERE
                (
                    ot.firstSeenDate < :date
                    OR (
                        ot.firstSeenDate = :date
                        AND (
                            :sessionId IS NULL
                            OR ot.firstSeenSessionId <= :sessionId
                        )
                    )
                )
                AND
                (
                    ot.lastSeenDate > :date
                    OR (
                        ot.lastSeenDate = :date
                        AND (
                            :sessionId IS NULL
                            OR ot.lastSeenSessionId >= :sessionId
                        )
                    )
                )
                AND (
                    :status IS NULL
                    OR UPPER(:status) = 'ALL'
                    OR UPPER(ot.status) = UPPER(:status)
                )
      )
    GROUP BY t.branch
    """)
        List<BranchRecordCount> countRecordsByBranch(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("sessionId") Long sessionId
        );


    /** Count of tracker entries by date + status, scoped to given GL IDs and optional session. */
    @Query("""
    SELECT COUNT(DISTINCT t)
    FROM Transactions t
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.lastSeenSessionId >= :sessionId
                )
            )
          )
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR UPPER(ot.status) = UPPER(:status)
          )
        """)
        long countTrackerByStatusAndDateAndGlIds(
                @Param("date") Date date,
                @Param("status") String status,
                @Param("glIds") List<Long> glIds,
                @Param("sessionId") Long sessionId
        );



    /** Sum of tranAmount for tracker entries matching a specific status on :date. */
    @Query("""
    SELECT COALESCE(SUM(DISTINCT t.tranAmount), 0)
    FROM Transactions t
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.lastSeenSessionId >= :sessionId
                )
            )
          )
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR UPPER(ot.status) = UPPER(:status)
          )
    """)
        BigDecimal sumTrackerAmountByStatusAndDateAndGlIds(
                @Param("date") Date date,
                @Param("status") String status,
                @Param("glIds") List<Long> glIds,
                @Param("sessionId") Long sessionId
        );

    /**
     * Paginated – transactions by historical status on :date,
     * scoped to GL IDs and optional session.
     */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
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
    ORDER BY t.tranDate DESC
    """)
        Page<Transactions> findByTrackerDateAndGlIdsAndStatusAndSession(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("sessionId") Long sessionId,
                Pageable pageable
        );

    /**
     * Credit-amortization-enabled-module counterpart of findByTrackerDateAndGlIdsAndStatusAndSession —
     * reads off CreditAmortizationTracker's window instead of NewOutstandingTracker, mirroring
     * TransactionsRepository.findByOutstandingStatusAtReconDateAndSourceCreditAmortization.
     * CreditAmortizationTracker has no session columns, so there's no session-based tie-break here.
     */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.creditAmortizationTrackers cat
    WHERE t.glMaintenance.id IN :glIds
      AND cat.firstSeenDate <= :date
      AND cat.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(cat.status) = UPPER(:status)
          )
    ORDER BY t.tranDate DESC
    """)
        Page<Transactions> findByCreditAmortizationTrackerDateAndGlIdsAndStatus(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                Pageable pageable
        );

    /**
     * Paginated – transactions by historical status AND source on :date.
     */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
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
      AND (:source IS NULL OR t.source = :source)
    ORDER BY t.tranAmount DESC
    """)
        Page<Transactions> findByTrackerDateAndGlIdsAndStatusAndSourceAndSession(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("source") SourceType source,
                @Param("sessionId") Long sessionId,
                Pageable pageable
        );

    /** Credit-amortization-enabled-module counterpart of findByTrackerDateAndGlIdsAndStatusAndSourceAndSession. */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.creditAmortizationTrackers cat
    WHERE t.glMaintenance.id IN :glIds
      AND cat.firstSeenDate <= :date
      AND cat.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(cat.status) = UPPER(:status)
          )
      AND (:source IS NULL OR t.source = :source)
    ORDER BY t.tranAmount DESC
    """)
        Page<Transactions> findByCreditAmortizationTrackerDateAndGlIdsAndStatusAndSource(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("source") SourceType source,
                Pageable pageable
        );

    /**
     * Full list for Excel – tracker entries with a specific status on :date.
     */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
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
    ORDER BY t.refNum DESC
    """)
        List<Transactions> findByTrackerDateAndGlIdsAndStatusForExcel(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("sessionId") Long sessionId
        );

    /** Credit-amortization-enabled-module counterpart of findByTrackerDateAndGlIdsAndStatusForExcel. */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.creditAmortizationTrackers cat
    WHERE t.glMaintenance.id IN :glIds
      AND cat.firstSeenDate <= :date
      AND cat.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(cat.status) = UPPER(:status)
          )
    ORDER BY t.refNum DESC
    """)
        List<Transactions> findByCreditAmortizationTrackerDateAndGlIdsAndStatusForExcel(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status
        );

    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND t.lastCheckedDate = :date
      AND UPPER(t.status) = UPPER(:status)
    ORDER BY t.refNum DESC
    """)
    List<Transactions> findByReconDateAndGlIdsAndStatusForExcel(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("status") String status
    );

    /**
     * Search with keyword – uses historical tracker status on :date.
     */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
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
      AND (:source IS NULL OR t.source = :source)
      AND (
            :search IS NULL
            OR :search = ''
            OR LOWER(t.tranId) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.rrn) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
          )
    ORDER BY t.tranDate DESC
    """)
    Page<Transactions> searchByTrackerDateAndGlIdsAndStatusAndSourceAndSession(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("status") String status,
            @Param("source") SourceType source,
            @Param("search") String search,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );

    /** Credit-amortization-enabled-module counterpart of searchByTrackerDateAndGlIdsAndStatusAndSourceAndSession. */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.creditAmortizationTrackers cat
    WHERE t.glMaintenance.id IN :glIds
      AND cat.firstSeenDate <= :date
      AND cat.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(cat.status) = UPPER(:status)
          )
      AND (:source IS NULL OR t.source = :source)
      AND (
            :search IS NULL
            OR :search = ''
            OR LOWER(t.tranId) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.rrn) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
          )
    ORDER BY t.tranDate DESC
    """)
    Page<Transactions> searchByCreditAmortizationTrackerDateAndGlIdsAndStatusAndSource(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("status") String status,
            @Param("source") SourceType source,
            @Param("search") String search,
            Pageable pageable
    );

    // ─── Match-date-based queries ─────────────────────────────────────────────

    /** Count of matched transactions on :date for the given GL IDs. */
    @Query("""
        SELECT COUNT(t)
        FROM Transactions t
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
    """)
    long countMatchesByDateAndGlIds(
            @Param("date")      Date date,
            @Param("glIds")     List<Long> glIds,
            @Param("sessionId") Long sessionId
    );

    /** Sum of tran_amount for matched transactions on :date. */
    @Query("""
        SELECT COALESCE(SUM(t.tranAmount), 0)
        FROM Transactions t
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
    """)
    java.math.BigDecimal sumMatchAmountByDateAndGlIds(
            @Param("date")      Date date,
            @Param("glIds")     List<Long> glIds,
            @Param("sessionId") Long sessionId
    );

    /** Paginated matched transactions on :date. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findMatchesByDateAndGlIds(
            @Param("date")      Date date,
            @Param("glIds")     List<Long> glIds,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );

    // ─── Range queries (see ReconType.supportsDateRange()) ───────────────────
    // A carried-forward record (e.g. still Pending across several days) must be counted once
    // per range, not once per day it happened to be outstanding — so these use a single
    // overlap check (firstSeenDate <= endDate AND lastSeenDate >= startDate) instead of
    // looping per-date and summing daily snapshots, which would double-count it.

    /** Count of matched transactions with matchDate anywhere in [startDate, endDate]. */
    @Query("""
        SELECT COUNT(t)
        FROM Transactions t
        WHERE t.matchDate BETWEEN :startDate AND :endDate
          AND t.glMaintenance.id IN :glIds
    """)
    long countMatchesByDateRangeAndGlIds(
            @Param("startDate") Date startDate,
            @Param("endDate")   Date endDate,
            @Param("glIds")     List<Long> glIds
    );

    /** Sum of tran_amount for matched transactions with matchDate anywhere in the range. */
    @Query("""
        SELECT COALESCE(SUM(t.tranAmount), 0)
        FROM Transactions t
        WHERE t.matchDate BETWEEN :startDate AND :endDate
          AND t.glMaintenance.id IN :glIds
    """)
    java.math.BigDecimal sumMatchAmountByDateRangeAndGlIds(
            @Param("startDate") Date startDate,
            @Param("endDate")   Date endDate,
            @Param("glIds")     List<Long> glIds
    );

    /** Paginated matched transactions with matchDate anywhere in the range. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate BETWEEN :startDate AND :endDate
          AND t.glMaintenance.id IN :glIds
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findMatchesByDateRangeAndGlIds(
            @Param("startDate") Date startDate,
            @Param("endDate")   Date endDate,
            @Param("glIds")     List<Long> glIds,
            Pageable pageable
    );

    /** Count of distinct transactions whose outstanding-tracker window for :status overlaps
     * [startDate, endDate] at all — each transaction counted once regardless of how many days
     * within the range it was outstanding for. */
    @Query("""
        SELECT COUNT(DISTINCT t)
        FROM Transactions t
        JOIN t.outstandingTrackers ot
        WHERE t.glMaintenance.id IN :glIds
          AND ot.firstSeenDate <= :endDate
          AND ot.lastSeenDate >= :startDate
          AND (
                :status IS NULL
                OR UPPER(:status) = 'ALL'
                OR UPPER(ot.status) = UPPER(:status)
              )
    """)
    long countTrackerByStatusAndDateRangeAndGlIds(
            @Param("startDate") Date startDate,
            @Param("endDate")   Date endDate,
            @Param("status")    String status,
            @Param("glIds")     List<Long> glIds
    );

    /** Sum of tranAmount for the same distinct-transaction set as countTrackerByStatusAndDateRangeAndGlIds. */
    @Query("""
        SELECT COALESCE(SUM(DISTINCT t.tranAmount), 0)
        FROM Transactions t
        JOIN t.outstandingTrackers ot
        WHERE t.glMaintenance.id IN :glIds
          AND ot.firstSeenDate <= :endDate
          AND ot.lastSeenDate >= :startDate
          AND (
                :status IS NULL
                OR UPPER(:status) = 'ALL'
                OR UPPER(ot.status) = UPPER(:status)
              )
    """)
    java.math.BigDecimal sumTrackerAmountByStatusAndDateRangeAndGlIds(
            @Param("startDate") Date startDate,
            @Param("endDate")   Date endDate,
            @Param("status")    String status,
            @Param("glIds")     List<Long> glIds
    );

    /** Paginated distinct transactions whose tracker window for :status overlaps the range. */
    @Query("""
        SELECT DISTINCT t
        FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        JOIN t.outstandingTrackers ot
        WHERE t.glMaintenance.id IN :glIds
          AND ot.firstSeenDate <= :endDate
          AND ot.lastSeenDate >= :startDate
          AND (
                :status IS NULL
                OR UPPER(:status) = 'ALL'
                OR :status = '*'
                OR UPPER(ot.status) = UPPER(:status)
              )
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findByTrackerDateRangeAndGlIdsAndStatus(
            @Param("startDate") Date startDate,
            @Param("endDate")   Date endDate,
            @Param("glIds")     List<Long> glIds,
            @Param("status")    String status,
            Pageable pageable
    );

    /** Credit-amortization-enabled-module counterpart of findByTrackerDateRangeAndGlIdsAndStatus. */
    @Query("""
        SELECT DISTINCT t
        FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        JOIN t.creditAmortizationTrackers cat
        WHERE t.glMaintenance.id IN :glIds
          AND cat.firstSeenDate <= :endDate
          AND cat.lastSeenDate >= :startDate
          AND (
                :status IS NULL
                OR UPPER(:status) = 'ALL'
                OR :status = '*'
                OR UPPER(cat.status) = UPPER(:status)
              )
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findByCreditAmortizationTrackerDateRangeAndGlIdsAndStatus(
            @Param("startDate") Date startDate,
            @Param("endDate")   Date endDate,
            @Param("glIds")     List<Long> glIds,
            @Param("status")    String status,
            Pageable pageable
    );

    /** Paginated ALL records (matched OR outstanding) touching the range at any point. */
    @Query("""
        SELECT t
        FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.glMaintenance.id IN :glIds
          AND (
                t.matchDate BETWEEN :startDate AND :endDate
                OR EXISTS (
                    SELECT 1 FROM t.outstandingTrackers ot
                    WHERE ot.firstSeenDate <= :endDate
                      AND ot.lastSeenDate >= :startDate
                )
              )
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findAllByDateRangeAndGlIds(
            @Param("startDate") Date startDate,
            @Param("endDate")   Date endDate,
            @Param("glIds")     List<Long> glIds,
            Pageable pageable
    );

    /** Paginated matched transactions on :date filtered by source. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND (:source IS NULL OR t.source = :source)
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findMatchesByDateAndGlIdsAndSource(
            @Param("date")      Date date,
            @Param("glIds")     List<Long> glIds,
            @Param("source")    SourceType source,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );

    /** List of matched transactions on :date (for Excel). */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.refNum DESC
    """)
    List<Transactions> findMatchesByDateAndGlIdsForExcel(
            @Param("date")      Date date,
            @Param("glIds")     List<Long> glIds,
            @Param("sessionId") Long sessionId
    );



    /** Search matched transactions on :date with keyword and optional source filter. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND (:source IS NULL OR t.source = :source)
          AND (
               :search IS NULL OR :search = ''
               OR LOWER(t.tranId)         LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.rrn)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
              )
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> searchMatchesByDateAndGlIds(
            @Param("date")      Date date,
            @Param("glIds")     List<Long> glIds,
            @Param("source")    SourceType source,
            @Param("search")    String search,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );

    // ─── Combined ALL queries (matches + tracker-based non-match records) ─────

    /** Paginated ALL records: matched on :date OR still-outstanding on :date. */
    @Query("""
    SELECT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND (
            (
                t.matchDate = :date
                AND (
                    :sessionId IS NULL
                    OR t.matchedOnSessionId = :sessionId
                )
            )
    
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE
                    (
                        ot.firstSeenDate < :date
                        OR (
                            ot.firstSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.firstSeenSessionId <= :sessionId
                            )
                        )
                    )
                    AND
                    (
                        ot.lastSeenDate > :date
                        OR (
                            ot.lastSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.lastSeenSessionId >= :sessionId
                            )
                        )
                    )
            )
          )
    ORDER BY t.tranDate DESC
    """)
        Page<Transactions> findAllByDateAndGlIdsAndSession(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("sessionId") Long sessionId,
                Pageable pageable
        );

    /** Paginated ALL records with source filter. */
    @Query("""
SELECT t
FROM Transactions t
JOIN FETCH t.glMaintenance gm
JOIN FETCH gm.moduleType mt
WHERE t.glMaintenance.id IN :glIds
  AND (:source IS NULL OR t.source = :source)
  AND (
        (
            t.matchDate = :date
            AND (
                :sessionId IS NULL
                OR t.matchedOnSessionId = :sessionId
            )
        )

        OR EXISTS (
            SELECT 1
            FROM t.outstandingTrackers ot
            WHERE
                (
                    ot.firstSeenDate < :date
                    OR (
                        ot.firstSeenDate = :date
                        AND (
                            :sessionId IS NULL
                            OR ot.firstSeenSessionId <= :sessionId
                        )
                    )
                )
                AND
                (
                    ot.lastSeenDate > :date
                    OR (
                        ot.lastSeenDate = :date
                        AND (
                            :sessionId IS NULL
                            OR ot.lastSeenSessionId >= :sessionId
                        )
                    )
                )
        )
      )
ORDER BY t.tranDate DESC
""")
    Page<Transactions> findAllByDateAndGlIdsAndSourceAndSession(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("source") SourceType source,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );


    /** List of ALL records on :date (for Excel). */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND (
            (
                t.matchDate = :date
                AND (
                    :sessionId IS NULL
                    OR t.matchedOnSessionId = :sessionId
                )
            )
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE
                    (
                        ot.firstSeenDate < :date
                        OR (
                            ot.firstSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.firstSeenSessionId <= :sessionId
                            )
                        )
                    )
                    AND
                    (
                        ot.lastSeenDate > :date
                        OR (
                            ot.lastSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.lastSeenSessionId >= :sessionId
                            )
                        )
                    )
            )
      )
    ORDER BY t.refNum DESC
    """)
        List<Transactions> findAllByDateAndGlIdsAndSessionForExcel(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("sessionId") Long sessionId
        );

    /** Search ALL records on :date with keyword and optional source filter. */
    @Query("""
    SELECT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND (:source IS NULL OR t.source = :source)
      AND (
            (
                t.matchDate = :date
                AND (
                    :sessionId IS NULL
                    OR t.matchedOnSessionId = :sessionId
                )
            )
    
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE
                    (
                        ot.firstSeenDate < :date
                        OR (
                            ot.firstSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.firstSeenSessionId <= :sessionId
                            )
                        )
                    )
                    AND
                    (
                        ot.lastSeenDate > :date
                        OR (
                            ot.lastSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.lastSeenSessionId >= :sessionId
                            )
                        )
                    )
            )
          )
      AND (
            :search IS NULL
            OR :search = ''
            OR LOWER(t.tranId) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.rrn) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
          )
    ORDER BY t.tranDate DESC
    """)
        Page<Transactions> searchAllByDateAndGlIdsAndSourceAndSession(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("source") SourceType source,
                @Param("search") String search,
                @Param("sessionId") Long sessionId,
                Pageable pageable
        );
    // ─── Session-aware queries (kept for matched/current-status use-cases) ────


    // ─── Legacy queries kept for backward-compatibility ───────────────────────

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) <= CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glMaintenanceIds
          AND t.status = "exception"
          AND t.postedFlag = "N"
          AND t.verifiedForPosting = :verifiedFlag
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findPendingExceptions(
            @Param("reconDate")       String reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
            @Param("verifiedFlag")    String verifiedFlag,
            Pageable pageable
    );




    @Query(
        nativeQuery = true,
        value = """
            SELECT COUNT(*) AS totalRecords,
                   COALESCE(SUM(CASE WHEN UPPER(status) = 'MATCH'     THEN 1 ELSE 0 END), 0) AS totalMatches,
                   COALESCE(SUM(CASE WHEN UPPER(status) <> 'MATCH'    THEN 1 ELSE 0 END), 0) AS totalNonMatched,
                   COALESCE(SUM(CASE WHEN UPPER(status) = 'EXCEPTION' THEN 1 ELSE 0 END), 0) AS totalExceptions
            FROM transactions
            WHERE recon_date = :date
              AND gl_maintenance_id = :glMaintenanceId
              AND status IS NOT NULL
            """
    )
    GeneralAnalyticsByGl getAnalyticsByReconDateAndGlId(
            @Param("date")             Date date,
            @Param("glMaintenanceId")  Long glMaintenanceId
    );

    @Query("""
        SELECT COUNT(t) AS totalRecords,
               COALESCE(SUM(CASE WHEN t.status = 'Match'     THEN 1 ELSE 0 END), 0) AS totalMatches,
               COALESCE(SUM(CASE WHEN t.status != 'Match'    THEN 1 ELSE 0 END), 0) AS totalNonMatched,
               COALESCE(SUM(CASE WHEN t.status = 'Exception' THEN 1 ELSE 0 END), 0) AS totalExceptions
        FROM Transactions t
        WHERE t.matchDate = :reconDate
          AND t.glMaintenance.id = :glId
          AND t.session.id = :sessionId
    """)
    GeneralAnalyticsByGl getAnalyticsByReconDateAndGlIdAndSession(
            @Param("reconDate")  Date reconDate,
            @Param("glId")       Long glId,
            @Param("sessionId")  Long sessionId
    );

    interface StatusCount {
        String getStatus();
        Long getCount();
        BigDecimal getAmount();
    }



    @Query("""
        SELECT COUNT(t)
        FROM Transactions t
        WHERE t.glMaintenance.id = :glId
          AND t.matchDate = :matchDate
          AND t.status = 'Match'
    """)
    long countMatchForGlAndMatchDate(
            @Param("matchDate")  Date matchDate,
            @Param("glId")       Long glId
    );

    @Query("""
        SELECT COUNT(t)
        FROM Transactions t
        WHERE t.glMaintenance.id = :glId
          AND t.session.id = :sessionId
          AND t.matchDate = :matchDate
          AND t.status = 'Match'
    """)
    long countMatchForGlAndMatchDateAndSession(
            @Param("matchDate")  Date matchDate,
            @Param("glId")       Long glId,
            @Param("sessionId")  Long sessionId
    );

    @Query("""
        SELECT COALESCE(SUM(t.tranAmount), 0)
        FROM Transactions t
        WHERE t.glMaintenance.id = :glId
          AND t.matchDate = :matchDate
          AND t.status = 'Match'
    """)
    BigDecimal sumMatchAmountForGlAndMatchDate(
            @Param("matchDate")  Date matchDate,
            @Param("glId")       Long glId
    );

    @Query("""
        SELECT COALESCE(SUM(t.tranAmount), 0)
        FROM Transactions t
        WHERE t.glMaintenance.id = :glId
          AND t.session.id = :sessionId
          AND t.matchDate = :matchDate
          AND t.status = 'Match'
    """)
    BigDecimal sumMatchAmountForGlAndMatchDateAndSession(
            @Param("matchDate")  Date matchDate,
            @Param("glId")       Long glId,
            @Param("sessionId")  Long sessionId
    );

    @Query("""
        SELECT ot.status AS status, COUNT(DISTINCT t) AS count, COALESCE(SUM(t.tranAmount), 0) AS amount
        FROM Transactions t
        JOIN t.outstandingTrackers ot
        WHERE t.glMaintenance.id = :glId
          AND ot.status <> 'Match'
          AND ot.firstSeenDate <= :date
          AND ot.lastSeenDate >= :date
        GROUP BY ot.status
    """)
    List<StatusCount> countByTrackerStatusForGlAndDate(
            @Param("date")  Date date,
            @Param("glId")  Long glId
    );

    @Query("""
    SELECT ot.status AS status,
           COUNT(DISTINCT t) AS count,
           COALESCE(SUM(t.tranAmount), 0) AS amount
    FROM Transactions t
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id = :glId
      AND ot.status <> 'Match'
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND ot.firstSeenSessionId <= :sessionId
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
                AND ot.lastSeenSessionId >= :sessionId
            )
          )
    GROUP BY ot.status
    """)
        List<StatusCount> countByTrackerStatusForGlAndDateAndSession(
                @Param("date") Date date,
                @Param("glId") Long glId,
                @Param("sessionId") Long sessionId
        );

    @Query("""
    SELECT t FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    LEFT JOIN t.session s
    WHERE CAST(t.reconDate AS DATE) <= CAST(:reconDate AS DATE)
      AND t.glMaintenance.id IN :glIds
      AND t.status IN :statuses
      AND (t.manualMatchStatus IS NULL OR CAST(t.manualMatchStatus AS string) <> 'PENDING')
      AND (:source IS NULL OR t.source = :source)
      AND (:sessionId IS NULL OR t.session.id = :sessionId)
      AND (
            :searchTerm = ''
            OR LOWER(COALESCE(t.rrn, '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(t.tranType, '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(t.tranParticular, '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(t.status, '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(t.tranId, '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(t.refNum, '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(gm.glName, '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(gm.glNumber, '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(CAST(t.source AS string), '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(CAST(t.tranAmount AS string), '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(CAST(t.reconDate AS string), '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(CAST(t.tranDate AS string), '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(CAST(t.valueDate AS string), '')) LIKE CONCAT('%', :searchTerm, '%')
            OR LOWER(COALESCE(s.sessionName, '')) LIKE CONCAT('%', :searchTerm, '%')
          )
""")
    Page<Transactions> findByReconDateAndGlIdsAndStatusesAndSourceAndSession(
            @Param("reconDate")  String reconDate,
            @Param("glIds")      List<Long> glIds,
            @Param("statuses")   List<String> statuses,
            @Param("source")     SourceType source,
            @Param("sessionId")  Long sessionId,
            @Param("searchTerm") String searchTerm,
            Pageable pageable
    );




    @Query("""
SELECT COUNT(t)
FROM Transactions t
JOIN t.outstandingTrackers ot
WHERE t.glMaintenance.id IN :glIds
  AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
  AND ot.status = :status
  AND (
        ot.firstSeenDate < :date
        OR (
            ot.firstSeenDate = :date
            AND (
                :sessionId IS NULL
                OR ot.firstSeenSessionId <= :sessionId
            )
        )
      )
  AND (
        ot.lastSeenDate > :date
        OR (
            ot.lastSeenDate = :date
            AND (
                :sessionId IS NULL
                OR ot.lastSeenSessionId >= :sessionId
            )
        )
      )
""")
    long countTrackerByStatusAndDateAndGlIdsAndBranchCode(
            @Param("date") Date date,
            @Param("status") String status,
            @Param("glIds") List<Long> glIds,
            @Param("branchCode") String branchCode,
            @Param("sessionId") Long sessionId
    );

    @Query("""
SELECT COALESCE(SUM(t.tranAmount), 0)
FROM Transactions t
JOIN t.outstandingTrackers ot
WHERE t.glMaintenance.id IN :glIds
  AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
  AND (
        ot.firstSeenDate < :date
        OR (
            ot.firstSeenDate = :date
            AND (
                :sessionId IS NULL
                OR ot.firstSeenSessionId <= :sessionId
            )
        )
      )
  AND (
        ot.lastSeenDate > :date
        OR (
            ot.lastSeenDate = :date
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
""")
    BigDecimal sumTrackerAmountByStatusAndDateAndGlIdsAndBranchCode(
            @Param("date") Date date,
            @Param("status") String status,
            @Param("glIds") List<Long> glIds,
            @Param("branchCode") String branchCode,
            @Param("sessionId") Long sessionId
    );


    @Query("""
        SELECT COUNT(t)
        FROM Transactions t
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
    """)
    long countMatchesByDateAndGlIdsAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("branchCode") String branchCode,
            @Param("sessionId") Long sessionId
    );

    @Query("""
        SELECT COALESCE(SUM(t.tranAmount), 0)
        FROM Transactions t
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
    """)
    java.math.BigDecimal sumMatchAmountByDateAndGlIdsAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("branchCode") String branchCode,
            @Param("sessionId") Long sessionId
    );

        @Query("""
        SELECT DISTINCT t
        FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        JOIN t.outstandingTrackers ot
        WHERE t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND (
                ot.firstSeenDate < :date
                OR (
                    ot.firstSeenDate = :date
                    AND (
                        :sessionId IS NULL
                        OR ot.firstSeenSessionId <= :sessionId
                    )
                )
              )
          AND (
                ot.lastSeenDate > :date
                OR (
                    ot.lastSeenDate = :date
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
        ORDER BY t.tranDate DESC
        """)
            Page<Transactions> findByTrackerDateAndGlIdsAndStatusAndSessionAndBranchCode(
                    @Param("date") Date date,
                    @Param("glIds") List<Long> glIds,
                    @Param("status") String status,
                    @Param("branchCode") String branchCode,
                    @Param("sessionId") Long sessionId,
                    Pageable pageable
            );

    /** Credit-amortization-enabled-module counterpart of findByTrackerDateAndGlIdsAndStatusAndSessionAndBranchCode. */
    @Query("""
        SELECT DISTINCT t
        FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        JOIN t.creditAmortizationTrackers cat
        WHERE t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND cat.firstSeenDate <= :date
          AND cat.lastSeenDate >= :date
          AND (
                :status IS NULL
                OR UPPER(:status) = 'ALL'
                OR :status = '*'
                OR UPPER(cat.status) = UPPER(:status)
              )
        ORDER BY t.tranDate DESC
        """)
            Page<Transactions> findByCreditAmortizationTrackerDateAndGlIdsAndStatusAndBranchCode(
                    @Param("date") Date date,
                    @Param("glIds") List<Long> glIds,
                    @Param("status") String status,
                    @Param("branchCode") String branchCode,
                    Pageable pageable
            );


    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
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
      AND (:source IS NULL OR t.source = :source)
    ORDER BY t.tranAmount DESC
    """)
        Page<Transactions> findByTrackerDateAndGlIdsAndStatusAndSourceAndSessionAndBranchCode(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("source") SourceType source,
                @Param("branchCode") String branchCode,
                @Param("sessionId") Long sessionId,
                Pageable pageable
        );

    /** Credit-amortization-enabled-module counterpart of findByTrackerDateAndGlIdsAndStatusAndSourceAndSessionAndBranchCode. */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.creditAmortizationTrackers cat
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND cat.firstSeenDate <= :date
      AND cat.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(cat.status) = UPPER(:status)
          )
      AND (:source IS NULL OR t.source = :source)
    ORDER BY t.tranAmount DESC
    """)
        Page<Transactions> findByCreditAmortizationTrackerDateAndGlIdsAndStatusAndSourceAndBranchCode(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("source") SourceType source,
                @Param("branchCode") String branchCode,
                Pageable pageable
        );


    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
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
      AND (:source IS NULL OR t.source = :source)
      AND (
            :search IS NULL
            OR :search = ''
            OR LOWER(t.tranId) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.rrn) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
          )
    ORDER BY t.tranDate DESC
    """)
        Page<Transactions> searchByTrackerDateAndGlIdsAndStatusAndSourceAndSessionAndBranchCode(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("source") SourceType source,
                @Param("search") String search,
                @Param("branchCode") String branchCode,
                @Param("sessionId") Long sessionId,
                Pageable pageable
        );

    /** Credit-amortization-enabled-module counterpart of searchByTrackerDateAndGlIdsAndStatusAndSourceAndSessionAndBranchCode. */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.creditAmortizationTrackers cat
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND cat.firstSeenDate <= :date
      AND cat.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(cat.status) = UPPER(:status)
          )
      AND (:source IS NULL OR t.source = :source)
      AND (
            :search IS NULL
            OR :search = ''
            OR LOWER(t.tranId) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.rrn) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
          )
    ORDER BY t.tranDate DESC
    """)
        Page<Transactions> searchByCreditAmortizationTrackerDateAndGlIdsAndStatusAndSourceAndBranchCode(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("source") SourceType source,
                @Param("search") String search,
                @Param("branchCode") String branchCode,
                Pageable pageable
        );

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findMatchesByDateAndGlIdsAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("branchCode") String branchCode,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND (:source IS NULL OR t.source = :source)
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findMatchesByDateAndGlIdsAndSourceAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("source") SourceType source,
            @Param("branchCode") String branchCode,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND (:source IS NULL OR t.source = :source)
          AND (
               :search IS NULL OR :search = ''
               OR LOWER(t.tranId)         LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.rrn)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
              )
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> searchMatchesByDateAndGlIdsAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("source") SourceType source,
            @Param("search") String search,
            @Param("branchCode") String branchCode,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );

    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND (
            (
                t.matchDate = :date
                AND (
                    :sessionId IS NULL
                    OR t.matchedOnSessionId = :sessionId
                )
            )
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE
                    (
                        ot.firstSeenDate < :date
                        OR (
                            ot.firstSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.firstSeenSessionId <= :sessionId
                            )
                        )
                    )
                    AND
                    (
                        ot.lastSeenDate > :date
                        OR (
                            ot.lastSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.lastSeenSessionId >= :sessionId
                            )
                        )
                    )
            )
          )
    ORDER BY t.tranDate DESC
    """)
        Page<Transactions> findAllByDateAndGlIdsAndSessionAndBranchCode(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("branchCode") String branchCode,
                @Param("sessionId") Long sessionId,
                Pageable pageable
        );

    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND (:source IS NULL OR t.source = :source)
      AND (
            (
                t.matchDate = :date
                AND (
                    :sessionId IS NULL
                    OR t.matchedOnSessionId = :sessionId
                )
            )
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE
                    (
                        ot.firstSeenDate < :date
                        OR (
                            ot.firstSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.firstSeenSessionId <= :sessionId
                            )
                        )
                    )
                    AND
                    (
                        ot.lastSeenDate > :date
                        OR (
                            ot.lastSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.lastSeenSessionId >= :sessionId
                            )
                        )
                    )
            )
          )
    ORDER BY t.tranDate DESC
    """)
        Page<Transactions> findAllByDateAndGlIdsAndSourceAndSessionAndBranchCode(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("source") SourceType source,
                @Param("branchCode") String branchCode,
                @Param("sessionId") Long sessionId,
                Pageable pageable
        );


    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND (:source IS NULL OR t.source = :source)
      AND (
            (
                t.matchDate = :date
                AND (
                    :sessionId IS NULL
                    OR t.matchedOnSessionId = :sessionId
                )
            )
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE
                    (
                        ot.firstSeenDate < :date
                        OR (
                            ot.firstSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.firstSeenSessionId <= :sessionId
                            )
                        )
                    )
                    AND
                    (
                        ot.lastSeenDate > :date
                        OR (
                            ot.lastSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.lastSeenSessionId >= :sessionId
                            )
                        )
                    )
            )
          )
      AND (
            :search IS NULL
            OR :search = ''
            OR LOWER(t.tranId) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.rrn) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
          )
    ORDER BY t.tranDate DESC
    """)
    Page<Transactions> searchAllByDateAndGlIdsAndSourceAndSessionAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("source") SourceType source,
            @Param("search") String search,
            @Param("branchCode") String branchCode,
            @Param("sessionId") Long sessionId,
            Pageable pageable
    );


    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND (
            ot.firstSeenDate < :date
            OR (
                ot.firstSeenDate = :date
                AND (
                    :sessionId IS NULL
                    OR ot.firstSeenSessionId <= :sessionId
                )
            )
          )
      AND (
            ot.lastSeenDate > :date
            OR (
                ot.lastSeenDate = :date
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
    ORDER BY t.refNum DESC
    """)
    List<Transactions> findByTrackerDateAndGlIdsAndStatusForExcelAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("status") String status,
            @Param("sessionId") Long sessionId,
            @Param("branchCode") String branchCode
    );

    /** Credit-amortization-enabled-module counterpart of findByTrackerDateAndGlIdsAndStatusForExcelAndBranchCode. */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.creditAmortizationTrackers cat
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND cat.firstSeenDate <= :date
      AND cat.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(cat.status) = UPPER(:status)
          )
    ORDER BY t.refNum DESC
    """)
    List<Transactions> findByCreditAmortizationTrackerDateAndGlIdsAndStatusForExcelAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("status") String status,
            @Param("branchCode") String branchCode
    );

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.refNum DESC
    """)
    List<Transactions> findMatchesByDateAndGlIdsForExcelAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId,
            @Param("branchCode") String branchCode
    );
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.matchDate = :date
          AND t.glMaintenance.id IN :glIds
          AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
          AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId)
        ORDER BY t.refNum DESC
    """)
    List<Transactions> findRecordsByDateAndGlIdsForExcelAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId,
            @Param("branchCode") String branchCode
    );

    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND (
            (
                t.matchDate = :date
                AND (
                    :sessionId IS NULL
                    OR t.matchedOnSessionId = :sessionId
                )
            )
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE
                    (
                        ot.firstSeenDate < :date
                        OR (
                            ot.firstSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.firstSeenSessionId <= :sessionId
                            )
                        )
                    )
                    AND
                    (
                        ot.lastSeenDate > :date
                        OR (
                            ot.lastSeenDate = :date
                            AND (
                                :sessionId IS NULL
                                OR ot.lastSeenSessionId >= :sessionId
                            )
                        )
                    )
            )
          )
    ORDER BY t.refNum DESC
    """)
    List<Transactions> findAllByDateAndGlIdsAndSessionForExcelAndBranchCode(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId,
            @Param("branchCode") String branchCode
    );

    // ─── Dashboard Analytics: Count ALL non-matched transactions ───

    /**
     * Count of ALL non-matched transactions for the given GL IDs on :date.
     * This includes all statuses except 'Match' (Pending, Exception, Auto Reversal, etc.)
     * Uses the transactions table directly based on reconDate and status.
     */
    @Query("""
    SELECT COUNT(t)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate = :date
      AND UPPER(t.status) <> 'MATCH'
      AND (:sessionId IS NULL OR t.session.id = :sessionId)
    """)
    long countAllTrackersByDateAndGlIds(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId
    );

    /**
     * Sum of tranAmount for ALL non-matched transactions for the given GL IDs on :date.
     * This includes all statuses except 'Match' (Pending, Exception, Auto Reversal, etc.)
     * Uses the transactions table directly based on reconDate and status.
     */
    @Query("""
    SELECT COALESCE(SUM(t.tranAmount), 0)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate = :date
      AND UPPER(t.status) <> 'MATCH'
      AND (:sessionId IS NULL OR t.session.id = :sessionId)
    """)
    BigDecimal sumAllTrackerAmountByDateAndGlIds(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId
    );

    /**
     * Count transactions by specific status using the transactions table directly.
     */
    @Query("""
    SELECT COUNT(t)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate = :date
      AND UPPER(t.status) = UPPER(:status)
      AND (:sessionId IS NULL OR t.session.id = :sessionId)
    """)
    long countByStatusAndDateAndGlIdsDirect(
            @Param("date") Date date,
            @Param("status") String status,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId
    );

    /**
     * Sum tranAmount by specific status using the transactions table directly.
     */
    @Query("""
    SELECT COALESCE(SUM(t.tranAmount), 0)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate = :date
      AND UPPER(t.status) = UPPER(:status)
      AND (:sessionId IS NULL OR t.session.id = :sessionId)
    """)
    BigDecimal sumAmountByStatusAndDateAndGlIdsDirect(
            @Param("date") Date date,
            @Param("status") String status,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId
    );

    /**
     * Count matched transactions using the transactions table directly (status = 'Match').
     */
    @Query("""
    SELECT COUNT(t)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate = :date
      AND UPPER(t.status) = 'MATCH'
      AND (:sessionId IS NULL OR t.session.id = :sessionId)
    """)
    long countMatchedByDateAndGlIdsDirect(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId
    );

    /**
     * Sum matched transaction amounts using the transactions table directly.
     */
    @Query("""
    SELECT COALESCE(SUM(t.tranAmount), 0)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate = :date
      AND UPPER(t.status) = 'MATCH'
      AND (:sessionId IS NULL OR t.session.id = :sessionId)
    """)
    BigDecimal sumMatchedAmountByDateAndGlIdsDirect(
            @Param("date") Date date,
            @Param("glIds") List<Long> glIds,
            @Param("sessionId") Long sessionId
    );

    // ─── Dashboard Analytics: Date Range Queries ───

    /**
     * Count matched transactions within a date range.
     */
    @Query("""
    SELECT COUNT(t)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate BETWEEN :startDate AND :endDate
      AND UPPER(t.status) = 'MATCH'
    """)
    long countMatchedByDateRangeAndGlIdsDirect(
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("glIds") List<Long> glIds
    );

    /**
     * Sum matched transaction amounts within a date range.
     */
    @Query("""
    SELECT COALESCE(SUM(t.tranAmount), 0)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate BETWEEN :startDate AND :endDate
      AND UPPER(t.status) = 'MATCH'
    """)
    BigDecimal sumMatchedAmountByDateRangeAndGlIdsDirect(
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("glIds") List<Long> glIds
    );

    /**
     * Count transactions by specific status within a date range.
     */
    @Query("""
    SELECT COUNT(t)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate BETWEEN :startDate AND :endDate
      AND UPPER(t.status) = UPPER(:status)
    """)
    long countByStatusAndDateRangeAndGlIdsDirect(
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("status") String status,
            @Param("glIds") List<Long> glIds
    );

    /**
     * Sum transaction amounts by specific status within a date range.
     */
    @Query("""
    SELECT COALESCE(SUM(t.tranAmount), 0)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate BETWEEN :startDate AND :endDate
      AND UPPER(t.status) = UPPER(:status)
    """)
    BigDecimal sumAmountByStatusAndDateRangeAndGlIdsDirect(
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("status") String status,
            @Param("glIds") List<Long> glIds
    );

    /**
     * Count all non-matched transactions within a date range.
     */
    @Query("""
    SELECT COUNT(t)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate BETWEEN :startDate AND :endDate
      AND UPPER(t.status) <> 'MATCH'
    """)
    long countAllNonMatchedByDateRangeAndGlIds(
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("glIds") List<Long> glIds
    );

    /**
     * Sum all non-matched transaction amounts within a date range.
     */
    @Query("""
    SELECT COALESCE(SUM(t.tranAmount), 0)
    FROM Transactions t
    WHERE t.glMaintenance.id IN :glIds
      AND t.reconDate BETWEEN :startDate AND :endDate
      AND UPPER(t.status) <> 'MATCH'
    """)
    BigDecimal sumAllNonMatchedAmountByDateRangeAndGlIds(
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate,
            @Param("glIds") List<Long> glIds
    );

}
