package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces.GFRFileReconType;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface ReconMgtRepo extends JpaRepository<ReconMgt, Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM recon_mgt WHERE module_type_id = :moduleTypeId AND recon_date = :reconDate ORDER BY id DESC")
    Optional<ReconMgt> findByModuleTypeIdAndReconDate(@Param("moduleTypeId") Long moduleTypeId, @Param("reconDate") Date reconDate);

    @Query(nativeQuery = true, value = """
          SELECT *
          FROM recon_mgt
          WHERE module_type_id = :moduleTypeId
          ORDER BY recon_date DESC
          """
    )
    List<ReconMgt> findAllByModuleTypeId(@Param("moduleTypeId") Long moduleTypeId);

    @Query("""
    SELECT r
    FROM ReconMgt r
    WHERE (:moduleTypeId IS NULL OR r.moduleType.id = :moduleTypeId)
    """)
    Page<ReconMgt> findByModuleTypeIdNullable(
            @Param("moduleTypeId") Long moduleTypeId,
            Pageable pageable
    );



    @Query(nativeQuery = true, value = "select file_type as fileType, recon_type as reconType from recon_file_config")
    List<GFRFileReconType> getFileTypeAndReconTypes();

    Optional<ReconMgt> findByModuleTypeAndReconDate(ModuleType moduleType, Date reconDate);
    Optional<ReconMgt> findByModuleTypeAndStatus(ModuleType moduleType, ReconMgtStatus status);
// change status to ReconMgtStatus
    Optional<ReconMgt> findTopByModuleTypeAndStatusTrueOrderByReconDateDesc(ModuleType moduleType);

    Optional<ReconMgt> findByModuleTypeAndStatusAndReconDate(ModuleType moduleType, ReconMgtStatus status, Date reconDate);

    Boolean existsByReconDateAndModuleType(Date reconDate, ModuleType moduleType);
    Boolean existsByModuleType(ModuleType moduleType);

    @Query(nativeQuery = true, value = """
          SELECT *
          FROM recon_mgt
          WHERE module_type_id = :moduleTypeId
            AND status = 'COMPLETED'
          ORDER BY recon_date DESC
          LIMIT 1
          """
    )
    Optional<ReconMgt> getLastReconRecord(@Param("moduleTypeId") Long moduleTypeId);

    Page<ReconMgtData> findByModuleType_Id(Long moduleTypeId, Pageable pageable);


    ReconMgt deleteReconMgtByModuleType_IdAndReconDate(ModuleType moduleType, Date reconDate);

}
