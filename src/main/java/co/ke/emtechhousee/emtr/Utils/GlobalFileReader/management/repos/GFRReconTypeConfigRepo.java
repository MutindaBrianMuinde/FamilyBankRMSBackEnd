package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRProductConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRReconTypeConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface GFRReconTypeConfigRepo extends JpaRepository<GFRReconTypeConfig, Long> {
    Optional<GFRReconTypeConfig> findByGlMaintenanceIdAndFileConfigId(Long glMaintenanceId, Long configId);
}
