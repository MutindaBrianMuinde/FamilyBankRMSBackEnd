package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.MatchesVarianceTracker;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface MatchVarianceTrackerRepository extends JpaRepository<MatchesVarianceTracker, Long> {
    Optional<MatchesVarianceTracker> findByGlMaintenanceAndReconDate(GlMaintenance glMaintenance, Date reconDate);
    void deleteByGlMaintenanceInAndReconDate(List<GlMaintenance> gls, Date reconDate);

    void deleteAllByGlMaintenanceAndReconDateGreaterThanEqual(GlMaintenance glMaintenance, Date reconDate);
}
