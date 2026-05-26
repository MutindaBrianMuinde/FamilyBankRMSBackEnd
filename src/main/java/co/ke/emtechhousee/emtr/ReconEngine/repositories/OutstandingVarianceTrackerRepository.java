package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.VarianceDetailsDTO;
import co.ke.emtechhousee.emtr.ReconEngine.models.OutstandingVarianceTracker;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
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
            o.netVariance
            )
            FROM OutstandingVarianceTracker o
            WHERE o.reconDate = :reconDate
            AND o.glMaintenance.id = :glId
            """)
    Optional<VarianceDetailsDTO> findByReconDateAndGlId(Date reconDate, Long glId);

    void deleteAllByGlMaintenanceAndReconDate(GlMaintenance glMaintenance, Date reconDate);
}
