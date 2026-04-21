package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.OutstandingVarianceTracker;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface OutstandingVarianceTrackerRepository extends JpaRepository<OutstandingVarianceTracker, Long> {
    void deleteByGlMaintenanceInAndReconDate(List<GlMaintenance> gls, Date reconDate);
}
