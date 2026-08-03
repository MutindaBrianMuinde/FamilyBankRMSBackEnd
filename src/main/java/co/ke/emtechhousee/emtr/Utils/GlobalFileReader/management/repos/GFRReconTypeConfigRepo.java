package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces.GFRFileReconType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRProductConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRReconTypeConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GFRReconTypeConfigRepo extends JpaRepository<GFRReconTypeConfig, Long> {
    Optional<GFRReconTypeConfig> findByGlMaintenanceIdAndFileConfigId(Long glMaintenanceId, Long configId);
    @Query(nativeQuery = true, value = "select file_type as fileType, recon_type as reconType from recon_file_config")
    List<GFRFileReconType> getFileTypeAndReconTypes();
}
