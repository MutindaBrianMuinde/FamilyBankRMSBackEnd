package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces.GFRFileReconType;
import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface ReconMgtRepo extends JpaRepository<ReconMgt, Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM recon_mgt WHERE type = :type ORDER BY id DESC")
    List<ReconMgt> findAllByType(@NonNull String type);


    Optional<ReconMgt> findTopByGlMaintenanceAndStatusOrderByReconDateDesc(GlMaintenance glMaintenance,Boolean status);

    @Query(nativeQuery = true, value = "select file_type as fileType, recon_type as reconType from recon_file_config")
    List<GFRFileReconType> getFileTypeAndReconTypes();

    Optional<ReconMgt> findByGlMaintenanceAndReconDate(GlMaintenance glMaintenance, Date reconDate);

    Optional<ReconMgt> findTopByTypeAndStatusTrueOrderByReconDateDesc(String type);

    void deleteByGlMaintenanceAndReconDate(GlMaintenance glMaintenance, Date reconDate);
}
