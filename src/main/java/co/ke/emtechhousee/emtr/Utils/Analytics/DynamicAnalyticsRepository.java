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

import java.util.Date;
import java.util.List;

@Repository
public interface DynamicAnalyticsRepository extends JpaRepository<Transactions, Long> {

    // ─── New session-aware queries used by analytics endpoints ───────────────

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
        WHERE t.reconDate = :reconDate
          AND t.glMaintenance.id = :glId
          AND t.session.id = :sessionId
    """)
    GeneralAnalyticsByGl getAnalyticsByReconDateAndGlIdAndSession(
            @Param("reconDate")  Date reconDate,
            @Param("glId")       Long glId,
            @Param("sessionId")  Long sessionId
    );

    @Query("""
    SELECT t FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE CAST(t.reconDate AS DATE) <= CAST(:reconDate AS DATE)
      AND t.glMaintenance.id IN :glIds
      AND t.status IN :statuses
      AND (t.manualMatchStatus IS NULL OR CAST(t.manualMatchStatus AS string) <> 'PENDING')
      AND (:source IS NULL OR t.source = :source)
      AND (:sessionId IS NULL OR t.session.id = :sessionId)
    ORDER BY t.tranAmount DESC
""")
    Page<Transactions> findByReconDateAndGlIdsAndStatusesAndSourceAndSession(
            @Param("reconDate")  String reconDate,
            @Param("glIds")      List<Long> glIds,
            @Param("statuses")   List<String> statuses,
            @Param("source")     SourceType source,
            @Param("sessionId")  Long sessionId,
            Pageable pageable
    );
}
