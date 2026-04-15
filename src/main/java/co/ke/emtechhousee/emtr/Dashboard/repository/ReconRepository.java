package co.ke.emtechhousee.emtr.Dashboard.repository;

import co.ke.emtechhousee.emtr.Dashboard.repository.Projection.KpiProjection;
import co.ke.emtechhousee.emtr.Dashboard.repository.Projection.TrendProjection;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface ReconRepository extends JpaRepository<Transactions, Long> {

    // ─── KPI Aggregates ───────────────────────────────────────────────
    @Query("""
        SELECT COUNT(t) AS totalTransactions,
               COALESCE(SUM(CASE WHEN t.status='MATCHED' THEN 1 ELSE 0 END), 0) AS matched,
               COALESCE(SUM(CASE WHEN t.status='EXCEPTION' THEN 1 ELSE 0 END), 0) AS exceptions,
               COALESCE(SUM(CASE WHEN t.status='REVERSAL' THEN 1 ELSE 0 END), 0) AS reversals
        FROM Transactions t
        WHERE (:moduleTypeId IS NULL OR t.moduleTypeId = :moduleTypeId)
          AND (:glId IS NULL OR t.glMaintenance.id = :glId)
          AND t.reconDate BETWEEN :startDate AND :endDate
    """)
    KpiProjection getKpis(@Param("moduleTypeId") Long moduleTypeId,
                          @Param("glId") Long glId,
                          @Param("startDate") Date startDate,
                          @Param("endDate") Date endDate);

    // ─── Trend Analytics ─────────────────────────────────────────────
    @Query(value = """
            SELECT EXTRACT(MONTH FROM recon_date) AS period, 
                   module_type_id AS moduleLabel, 
                   COUNT(*) AS count
            FROM transactions
            WHERE (:moduleTypeId IS NULL OR module_type_id = :moduleTypeId)
              AND (:glId IS NULL OR gl_maintenance_id = :glId)
              AND recon_date BETWEEN :startDate AND :endDate
            GROUP BY module_type_id, EXTRACT(MONTH FROM recon_date)
            ORDER BY period ASC
        """, nativeQuery = true)
    List<TrendProjection> getTrends(@Param("moduleTypeId") Long moduleTypeId,
                                    @Param("glId") Long glId,
                                    @Param("startDate") Date startDate,
                                    @Param("endDate") Date endDate);

    // ─── Paginated transactions by status and session ───────────────
    @Query("""
        SELECT t FROM Transactions t
        JOIN FETCH t.glMaintenance gm
        WHERE t.reconDate BETWEEN :startDate AND :endDate
          AND (:moduleTypeId IS NULL OR t.moduleTypeId = :moduleTypeId)
          AND (:glId IS NULL OR t.glMaintenance.id = :glId)
          AND (:status IS NULL OR t.status = :status)
          AND (:sessionId IS NULL OR t.session.id = :sessionId)
        ORDER BY t.tranDate DESC
    """)
    Page<Transactions> fetchTransactions(@Param("moduleTypeId") Long moduleTypeId,
                                         @Param("glId") Long glId,
                                         @Param("status") String status,
                                         @Param("sessionId") Long sessionId,
                                         @Param("startDate") Date startDate,
                                         @Param("endDate") Date endDate,
                                         Pageable pageable);
}