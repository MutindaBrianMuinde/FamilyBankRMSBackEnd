package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.VarianceTracker;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface VarianceTrackerRepository extends JpaRepository<VarianceTracker, Long> {
    Optional<VarianceTracker> findByGlMaintenanceAndReconDate(GlMaintenance glMaintenance, Date reconDate);
    void deleteByGlMaintenanceInAndReconDate(List<GlMaintenance> gls, Date reconDate);
}