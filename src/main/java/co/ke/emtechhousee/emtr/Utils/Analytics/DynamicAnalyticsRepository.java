package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

@Repository
public interface DynamicAnalyticsRepository extends JpaRepository<Transactions, Long> {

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
            WHERE ot.firstSeenDate <= :date
              AND ot.lastSeenDate >= :date
              AND (
                    :status IS NULL
                    OR UPPER(:status) = 'ALL'
                    OR UPPER(ot.status) = UPPER(:status)
              )
              AND (
                    :sessionId IS NULL
                    OR (
                        ot.firstSeenSessionId <= :sessionId
                        AND ot.lastSeenSessionId >= :sessionId
                    )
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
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
     * Paginated – transactions by historical status AND source on :date.
     */
    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (:source IS NULL OR t.source = :source)
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
      )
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
      )
    ORDER BY t.refNum DESC
    """)
        List<Transactions> findByTrackerDateAndGlIdsAndStatusForExcel(
                @Param("date") Date date,
                @Param("glIds") List<Long> glIds,
                @Param("status") String status,
                @Param("sessionId") Long sessionId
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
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
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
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
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.glMaintenance.id IN :glIds
          AND (
            (t.matchDate = :date
             AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId))
    
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE ot.firstSeenDate <= :date
                  AND ot.lastSeenDate >= :date
                  AND (
                        :sessionId IS NULL
                        OR (
                            ot.firstSeenSessionId <= :sessionId
                            AND ot.lastSeenSessionId >= :sessionId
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
    SELECT t FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE t.glMaintenance.id IN :glIds
      AND (:source IS NULL OR t.source = :source)
      AND (
        (t.matchDate = :date
         AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId))

        OR EXISTS (
            SELECT 1
            FROM t.outstandingTrackers ot
            WHERE ot.firstSeenDate <= :date
              AND ot.lastSeenDate >= :date
              AND (
                    :sessionId IS NULL
                    OR (
                        ot.firstSeenSessionId <= :sessionId
                        AND ot.lastSeenSessionId >= :sessionId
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
                WHERE ot.firstSeenDate <= :date
                  AND ot.lastSeenDate >= :date
                  AND (
                        :sessionId IS NULL
                        OR (
                            ot.firstSeenSessionId <= :sessionId
                            AND ot.lastSeenSessionId >= :sessionId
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
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE t.glMaintenance.id IN :glIds
          AND (:source IS NULL OR t.source = :source)
          AND (
            (t.matchDate = :date
             AND (:sessionId IS NULL OR t.matchedOnSessionId = :sessionId))
    
            OR EXISTS (
                SELECT 1
                FROM t.outstandingTrackers ot
                WHERE ot.firstSeenDate <= :date
                  AND ot.lastSeenDate >= :date
                  AND (
                        :sessionId IS NULL
                        OR (
                            ot.firstSeenSessionId <= :sessionId
                            AND ot.lastSeenSessionId >= :sessionId
                        )
                      )
            )
          )
          AND (
               :search IS NULL OR :search = ''
               OR LOWER(t.tranId)         LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.rrn)            LIKE LOWER(CONCAT('%', :search, '%'))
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

    /** Paginated transactions filtered by GL IDs, status, and optionally session. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glIds
          AND t.status IS NOT NULL
          AND (:status = 'ALL' OR :status = '*' OR t.status = :status)
          AND (:sessionId IS NULL OR t.session.id = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> findByReconDateAndGlIdsAndStatusAndSession(
            @Param("reconDate")  String reconDate,
            @Param("glIds")      List<Long> glIds,
            @Param("status")     String status,
            @Param("sessionId")  Long sessionId,
            Pageable pageable
    );

    /** Paginated transactions filtered by GL IDs, status, source, and optionally session. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glIds
          AND (:status = 'ALL' OR :status = '*' OR t.status = :status)
          AND (:source IS NULL OR t.source = :source)
          AND (:sessionId IS NULL OR t.session.id = :sessionId)
        ORDER BY t.tranAmount DESC
    """)
    Page<Transactions> findByReconDateAndGlIdsAndStatusAndSourceAndSession(
            @Param("reconDate")  String reconDate,
            @Param("glIds")      List<Long> glIds,
            @Param("status")     String status,
            @Param("source")     SourceType source,
            @Param("sessionId")  Long sessionId,
            Pageable pageable
    );

    /** Full list (for Excel) – all statuses, optionally filtered by session. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glIds
          AND (:sessionId IS NULL OR t.session.id = :sessionId)
        ORDER BY t.refNum DESC
    """)
    List<Transactions> findByReconDateAndGlIdsAndSession(
            @Param("reconDate")  String reconDate,
            @Param("glIds")      List<Long> glIds,
            @Param("sessionId")  Long sessionId
    );

    /** Full list (for Excel) – specific status, optionally filtered by session. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glIds
          AND t.status = :status
          AND (:sessionId IS NULL OR t.session.id = :sessionId)
        ORDER BY t.refNum DESC
    """)
    List<Transactions> findByReconDateAndGlIdsAndStatusForExcel(
            @Param("reconDate")  String reconDate,
            @Param("glIds")      List<Long> glIds,
            @Param("status")     String status,
            @Param("sessionId")  Long sessionId
    );

    /** Search with keyword, status, source, and optional session filter. */
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glIds
          AND (:status = 'ALL' OR :status = '*' OR t.status = :status)
          AND (:source IS NULL OR t.source = :source)
          AND (
               :search IS NULL OR :search = ''
               OR LOWER(t.rrn)               LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.solId)              LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.customerAccount)    LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranId)             LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.branch)             LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.agentCode)          LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.refNum)             LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranRemarks)        LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranParticular)     LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranParticular2)    LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranType)           LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.refCurrency)        LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.accountCurrency)    LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.transactionCurrency) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.channel)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.invoiceId)          LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.consumerId)         LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranEventCode)      LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.paymentTrackingId)  LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranStatus)         LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.statementAccount)   LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.glAccount)          LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.phoneNumber)        LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.cardNumber)         LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.serialNumber)       LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.status)             LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.description)        LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.exceptionReason)    LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnF)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnG)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnH)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnI)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnJ)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnK)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnL)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnM)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnN)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnW)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnX)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnY)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.columnZ)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.postedFlag)                    LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.verifiedForPosting)            LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.postedComent)                  LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.VerifiedBy)                    LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.markedBy)                      LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.manualMatchReason)              LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.manualMatchRequestedBy)         LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.manualMatchReviewedBy)          LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.uniqueRef)                     LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.correspondingRef)              LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.createdBy)                     LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.updatedBy)                     LIKE LOWER(CONCAT('%', :search, '%'))
              )
          AND (:sessionId IS NULL OR t.session.id = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> searchByReconDateAndGlIdsAndStatusAndSourceAndSession(
            @Param("reconDate")  String reconDate,
            @Param("glIds")      List<Long> glIds,
            @Param("status")     String status,
            @Param("source")     SourceType source,
            @Param("search")     String search,
            @Param("sessionId")  Long sessionId,
            Pageable pageable
    );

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

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glMaintenanceIds
          AND (:status = 'ALL' OR :status = '*' OR t.status = :status)
          AND (:source IS NULL OR :source = 'ALL' OR :source = '*' OR t.source = :source)
        ORDER BY t.tranAmount DESC
    """)
    Page<Transactions> findByReconDateAndModuleIdAndStatusAndSource(
            @Param("reconDate")       String reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
            @Param("status")          String status,
            @Param("source")          SourceType source,
            Pageable pageable
    );

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glMaintenanceIds
          AND (:status = 'ALL' OR :status = '*' OR t.status = :status)
          AND (:source IS NULL OR :source = 'ALL' OR :source = '*' OR t.source = :source)
          AND (
               :search IS NULL OR :search = ''
               OR LOWER(t.tranId)        LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.rrn)           LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
              )
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> searchByReconDateAndModuleIdAndStatusAndSource(
            @Param("reconDate")       String reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
            @Param("status")          String status,
            @Param("source")          SourceType source,
            @Param("search")          String search,
            Pageable pageable
    );

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glMaintenanceIds
          AND t.status = :status
        ORDER BY t.refNum DESC
    """)
    List<Transactions> findByReconDateAndModuleIdAndStatus(
            @Param("reconDate")       String reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
            @Param("status")          String status
    );

    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glMaintenanceIds
        ORDER BY t.refNum DESC
    """)
    List<Transactions> findByReconDateAndModuleId(
            @Param("reconDate")       String reconDate,
            @Param("glMaintenanceIds") List<Long> glMaintenanceIds
    );

    @Query(
        nativeQuery = true,
        value = """
            SELECT COUNT(*) AS totalRecords,
                   SUM(CASE WHEN UPPER(status) = 'Match'     THEN 1 ELSE 0 END) AS totalMatches,
                   SUM(CASE WHEN UPPER(status) <> 'Match'    THEN 1 ELSE 0 END) AS totalNonMatched,
                   SUM(CASE WHEN UPPER(status) = 'Exception' THEN 1 ELSE 0 END) AS totalExceptions
            FROM transactions
            WHERE recon_date = :date
              AND module_type_id = :moduleTypeId
              AND status IS NOT NULL
            """
    )
    GeneralAnalytics getAnalyticsByReconDateAndModuleTypeId(
            @Param("date")        Date date,
            @Param("moduleTypeId") Long moduleTypeId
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

    // t.status is mutable — it reflects a record's CURRENT state, not its state as of a given
    // recon date, so a plain "WHERE reconDate = :date GROUP BY status" drifts wrong for any
    // record that was carried forward or re-matched after its original recon run. Match records
    // stop being tracked as outstanding once matched, so they're counted separately via
    // matchDate; every other status is read from outstandingTrackers' firstSeenDate/lastSeenDate,
    // which is the actual historical-status-as-of-a-date record (same pattern already used by
    // countTrackerByStatusAndDateAndGlIds / findByTrackerDateAndGlIdsAndStatusAndSession above).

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
        SELECT ot.status AS status, COUNT(DISTINCT t) AS count, COALESCE(SUM(t.tranAmount), 0) AS amount
        FROM Transactions t
        JOIN t.outstandingTrackers ot
        WHERE t.glMaintenance.id = :glId
          AND ot.status <> 'Match'
          AND ot.firstSeenDate <= :date
          AND ot.lastSeenDate >= :date
          AND ot.firstSeenSessionId <= :sessionId
          AND ot.lastSeenSessionId >= :sessionId
        GROUP BY ot.status
    """)
    List<StatusCount> countByTrackerStatusForGlAndDateAndSession(
            @Param("date")       Date date,
            @Param("glId")       Long glId,
            @Param("sessionId")  Long sessionId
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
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

    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (:source IS NULL OR t.source = :source)
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
      )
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

    @Query("""
    SELECT DISTINCT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    JOIN t.outstandingTrackers ot
    WHERE t.glMaintenance.id IN :glIds
      AND LOWER(COALESCE(t.branch, '')) = LOWER(:branchCode)
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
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
            OR LOWER(t.tranId)         LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.rrn)            LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.tranParticular) LIKE LOWER(CONCAT('%', :search, '%'))
      )
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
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
                WHERE ot.firstSeenDate <= :date
                  AND ot.lastSeenDate >= :date
                  AND (
                        :sessionId IS NULL
                        OR (
                            ot.firstSeenSessionId <= :sessionId
                            AND ot.lastSeenSessionId >= :sessionId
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
                WHERE ot.firstSeenDate <= :date
                  AND ot.lastSeenDate >= :date
                  AND (
                        :sessionId IS NULL
                        OR (
                            ot.firstSeenSessionId <= :sessionId
                            AND ot.lastSeenSessionId >= :sessionId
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
                WHERE ot.firstSeenDate <= :date
                  AND ot.lastSeenDate >= :date
                  AND (
                        :sessionId IS NULL
                        OR (
                            ot.firstSeenSessionId <= :sessionId
                            AND ot.lastSeenSessionId >= :sessionId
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
      AND ot.firstSeenDate <= :date
      AND ot.lastSeenDate >= :date
      AND (
            :status IS NULL
            OR UPPER(:status) = 'ALL'
            OR :status = '*'
            OR UPPER(ot.status) = UPPER(:status)
      )
      AND (
            :sessionId IS NULL
            OR (
                ot.firstSeenSessionId <= :sessionId
                AND ot.lastSeenSessionId >= :sessionId
            )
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
                WHERE ot.firstSeenDate <= :date
                  AND ot.lastSeenDate >= :date
                  AND (
                        :sessionId IS NULL
                        OR (
                            ot.firstSeenSessionId <= :sessionId
                            AND ot.lastSeenSessionId >= :sessionId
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
}
