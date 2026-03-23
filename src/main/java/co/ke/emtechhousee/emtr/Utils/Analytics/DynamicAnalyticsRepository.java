package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.bouncycastle.math.raw.Mod;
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


        @Query("""
            SELECT t
            FROM Transactions t
            JOIN FETCH t.glMaintenance gm
            JOIN FETCH gm.moduleType mt
            WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
              AND t.glMaintenance.id IN :glMaintenanceIds
              AND t.status IS NOT NULL
              AND (
                    :status = 'ALL'
                    OR :status = '*'
                    OR t.status = :status
                  )
            ORDER BY t.tranDate DESC
        """)
        Page<Transactions> findByReconDateAndModuleIdAndStatus(
                @Param("reconDate") String reconDate,
                @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
                @Param("status") String status,
                Pageable pageable
        );
        @Query("""
    SELECT t
    FROM Transactions t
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
                @Param("reconDate") String reconDate,
                @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
                @Param("verifiedFlag")String verifiedFlag,
                Pageable pageable
        );

        @Query("""
            SELECT t
            FROM Transactions t
            JOIN FETCH t.glMaintenance gm
            JOIN FETCH gm.moduleType mt
            WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
              AND t.glMaintenance.id IN :glMaintenanceIds
              AND (
                    :status = 'ALL'
                    OR :status = '*'
                    OR t.status = :status
                  )
              AND (
                    :source IS NULL
                    OR :source = 'ALL'
                    OR :source = '*'
                    OR t.source = :source
                  )
            ORDER BY t.tranAmount DESC
        """)
        Page<Transactions> findByReconDateAndModuleIdAndStatusAndSource(
                @Param("reconDate") String reconDate,
                @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
                @Param("status") String status,
                @Param("source") SourceType source,
                Pageable pageable
        );

        @Query("""
            SELECT t
            FROM Transactions t
            JOIN FETCH t.glMaintenance gm
            JOIN FETCH gm.moduleType mt
            WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
              AND t.glMaintenance.id IN :glMaintenanceIds
        
              AND (
                    :status = 'ALL'
                    OR :status = '*'
                    OR t.status = :status
                  )
        
              AND (
                    :source IS NULL
                    OR :source = 'ALL'
                    OR :source = '*'
                    OR t.source = :source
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
        Page<Transactions> searchByReconDateAndModuleIdAndStatusAndSource(
                @Param("reconDate") String reconDate,
                @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
                @Param("status") String status,
                @Param("source") SourceType source,
                @Param("search") String search,
                Pageable pageable
        );



        @Query("""
        SELECT t 
        FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glMaintenanceIds
          AND t.status = :status
        ORDER BY t.refNum DESC
        """)
        List<Transactions> findByReconDateAndModuleIdAndStatus(
                @Param("reconDate") String reconDate,
                @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
                @Param("status") String status
        );

        @Query("""
        SELECT t 
        FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE CAST(t.reconDate AS DATE) = CAST(:reconDate AS DATE)
          AND t.glMaintenance.id IN :glMaintenanceIds
        ORDER BY t.refNum DESC
        """)
        List<Transactions> findByReconDateAndModuleId(@Param("reconDate") String reconDate, @Param("glMaintenanceIds") List<Long> glMaintenanceIds);

        @Query(
                nativeQuery = true,
                value =
                        """
                        SELECT
                            COUNT(*) AS totalRecords,
                            SUM(CASE WHEN UPPER(status) = 'MATCH' THEN 1 ELSE 0 END) AS totalMatches,
                            SUM(CASE WHEN UPPER(status) <> 'MATCH' THEN 1 ELSE 0 END) AS totalNonMatched,
                            SUM(CASE WHEN UPPER(status) = 'EXCEPTION' THEN 1 ELSE 0 END) AS totalExceptions
                        FROM transactions
                        WHERE recon_date = :date
                          AND module_type_id = :moduleTypeId
                          AND status IS NOT NULL
                        """
        )
        GeneralAnalytics getAnalyticsByReconDateAndModuleTypeId(@Param("date") Date date, @Param("moduleTypeId") Long moduleTypeId);


        @Query(
            nativeQuery = true,
                value = """
                        SELECT
                            COUNT(*) AS totalRecords,
                            COALESCE(SUM(CASE WHEN UPPER(status) = 'MATCH' THEN 1 ELSE 0 END), 0) AS totalMatches,
                            COALESCE(SUM(CASE WHEN UPPER(status) <> 'MATCH' THEN 1 ELSE 0 END), 0) AS totalNonMatched,
                            COALESCE(SUM(CASE WHEN UPPER(status) = 'EXCEPTION' THEN 1 ELSE 0 END), 0) AS totalExceptions
                        FROM transactions
                        WHERE recon_date = :date
                          AND gl_maintenance_id = :glMaintenanceId
                          AND status IS NOT NULL
                        """
        )
        GeneralAnalyticsByGl getAnalyticsByReconDateAndGlId(@Param("date") Date date, @Param("glMaintenanceId") Long glMaintenanceId);

        @Query("""
    SELECT
        COUNT(t) AS totalRecords,
        COALESCE(SUM(CASE WHEN t.status = 'Match' THEN 1 ELSE 0 END), 0) AS totalMatches,
        COALESCE(SUM(CASE WHEN t.status != 'Match' THEN 1 ELSE 0 END), 0) AS totalNonMatched,
        COALESCE(SUM(CASE WHEN t.status = 'Exception' THEN 1 ELSE 0 END), 0) AS totalExceptions
    FROM Transactions t
    WHERE t.reconDate = :reconDate
      AND t.glMaintenance.id = :glId
      AND t.session.id = :sessionId
    """)
        GeneralAnalyticsByGl getAnalyticsByReconDateAndGlIdAndSession(
                @Param("reconDate") Date reconDate,
                @Param("glId") Long glId,
                @Param("sessionId") Long sessionId);
}

