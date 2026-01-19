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
      AND t.source = :source
    ORDER BY t.tranDate DESC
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
        WHERE FUNCTION('DATE_FORMAT', t.reconDate, '%Y-%m-%d') = :reconDate
          AND t.glMaintenance.id IN :glMaintenanceIds
          AND t.status = :status
          AND t.source = :source
        ORDER BY t.tranDate DESC
        """)
        List<Transactions> findByReconDateAndModuleIdAndStatusAndSource(
                @Param("reconDate") String reconDate,
                @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
                @Param("status") String status,
                @Param("source") SourceType source
        );

        @Query("""
        SELECT t 
        FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        JOIN FETCH gm.moduleType mt
        WHERE FUNCTION('DATE_FORMAT', t.reconDate, '%Y-%m-%d') = :reconDate
          AND t.glMaintenance.id IN :glMaintenanceIds
          AND t.source = :source
        ORDER BY t.tranDate DESC
        """)
        List<Transactions> findByReconDateAndModuleIdAndSource(
                @Param("reconDate") String reconDate,
                @Param("glMaintenanceIds") List<Long> glMaintenanceIds,
                @Param("source") SourceType source
        );}

