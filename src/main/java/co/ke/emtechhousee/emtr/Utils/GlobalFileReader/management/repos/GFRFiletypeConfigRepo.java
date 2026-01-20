package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFiletypeConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRReconTypeConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface GFRFiletypeConfigRepo extends JpaRepository<GFRFiletypeConfig, Long> {
    Optional<GFRFiletypeConfig> findByGlMaintenanceIdAndFileConfigId(Long glMaintenanceId, Long configId);
}
