package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DynamicAnalyticsRepository extends JpaRepository<Transactions, Long> {


        @Query("""
    SELECT t
    FROM Transactions t
    JOIN FETCH t.glMaintenance gm
    JOIN FETCH gm.moduleType mt
    WHERE FUNCTION('DATE_FORMAT', t.reconDate, '%Y-%m-%d') = :reconDate
      AND t.glMaintenance.id IN :glMaintenanceIds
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
    WHERE FUNCTION('DATE_FORMAT', t.reconDate, '%Y-%m-%d') <= :reconDate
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
        WHERE FUNCTION('DATE_FORMAT', t.reconDate, '%Y-%m-%d') = :reconDate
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
        WHERE FUNCTION('DATE_FORMAT', t.reconDate, '%Y-%m-%d') = :reconDate
          AND t.glMaintenance.id IN :glMaintenanceIds
        ORDER BY t.refNum DESC
        """)
        List<Transactions> findByReconDateAndModuleId(
                @Param("reconDate") String reconDate,
                @Param("glMaintenanceIds") List<Long> glMaintenanceIds
        );}

