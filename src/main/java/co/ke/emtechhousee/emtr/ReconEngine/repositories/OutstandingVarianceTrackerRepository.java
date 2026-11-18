package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.VarianceDetailsDTO;
import co.ke.emtechhousee.emtr.ReconEngine.models.OutstandingVarianceTracker;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface OutstandingVarianceTrackerRepository extends JpaRepository<OutstandingVarianceTracker, Long> {
    void deleteByReconDateAndGlMaintenanceIn(Date reconDate, List<GlMaintenance> gls);

    @Query("""
            SELECT new co.ke.emtechhousee.emtr.ReconEngine.dtos.VarianceDetailsDTO(
            o.sourceClosingBalance,
            o.destinationClosingBalance,
            o.netVariance,
            o.reconDate,
            o.branch,
            o.currency
            )
            FROM OutstandingVarianceTracker o
            WHERE o.reconDate = :reconDate
            AND o.glMaintenance.id = :glId
            """)
    List<VarianceDetailsDTO> findByReconDateAndGlId(Date reconDate, Long glId);

    @Query("""
    SELECT new co.ke.emtechhousee.emtr.ReconEngine.dtos.VarianceDetailsDTO(
        o.sourceClosingBalance,
        o.destinationClosingBalance,
        o.netVariance,
        o.reconDate,
        o.branch,
        o.currency
    )
    FROM OutstandingVarianceTracker o
    WHERE o.reconDate = :reconDate
      AND o.glMaintenance.id = :glId
      AND (:branchCode IS NULL OR o.branch = :branchCode)
      AND (:currencyCode IS NULL OR o.currency = :currencyCode)
    """)
    List<VarianceDetailsDTO> findVarianceDetails(@Param("reconDate") Date reconDate, @Param("glId") Long glId, @Param("branchCode") String branchCode, @Param("currencyCode") String currencyCode);
    void deleteAllByGlMaintenanceAndReconDateGreaterThanEqual(GlMaintenance glMaintenance, Date reconDate);

    void deleteByReconDateAndGlMaintenanceAndBranchAndCurrency(Date reconDate, GlMaintenance glMaintenance, String branch, String currency);
}
