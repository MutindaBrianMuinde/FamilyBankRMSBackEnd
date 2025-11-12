package co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface FileConfigRepository extends JpaRepository<FileConfig, Long> {
    
    @Query("SELECT f FROM FileConfig f WHERE f.glMaintenance.id = :glMaintenanceId AND f.deletedBy IS NULL")
    List<FileConfig> findByGlMaintenanceId(@Param("glMaintenanceId") Long glMaintenanceId);
    
    @Query("SELECT f FROM FileConfig f WHERE f.fileType = :fileType AND f.deletedBy IS NULL")
    List<FileConfig> findByFileType(@Param("fileType") FileType fileType);
    
    @Query("SELECT f FROM FileConfig f WHERE f.status = :status AND f.deletedBy IS NULL")
    List<FileConfig> findByStatus(@Param("status") Boolean status);
    
    @Query("SELECT f FROM FileConfig f LEFT JOIN FETCH f.glMaintenance WHERE f.deletedBy IS NULL")
    List<FileConfig> findAllActive();
    
    @Query("SELECT f FROM FileConfig f LEFT JOIN FETCH f.glMaintenance WHERE f.id = :id AND f.deletedBy IS NULL")
    Optional<FileConfig> findByIdAndNotDeleted(@Param("id") Long id);
}