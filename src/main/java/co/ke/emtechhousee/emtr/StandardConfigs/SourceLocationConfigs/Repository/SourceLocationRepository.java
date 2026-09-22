package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationFileConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface SourceLocationRepository extends JpaRepository<SourceLocation, Long> {

    Page<SourceLocation> findByStatus(Boolean status, Pageable pageable);

    List<SourceLocation> findAllByReconFileConfigId(Long reconFileConfigId);

    List<SourceLocation> findBySourceType(SourceType sourceType);

    @Query("SELECT sl FROM SourceLocation sl WHERE " +
            "LOWER(sl.hostname) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.sourceType) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.reconFileConfig.glMaintenance.glNumber) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.reconFileConfig.glMaintenance.glName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.reconFileConfig.glMaintenance.moduleType.moduleName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.reconFileConfig.fileType) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.reconFileConfig.fileName) LIKE LOWER(CONCAT('%', :query, '%'))")
    Page<SourceLocation> search(@Param("query") String query, Pageable pageable);

    Optional<SourceLocation> findByReconFileConfigIdAndSourceType(Long reconFileConfigId, SourceType sourceType);

    @Query("SELECT s FROM SourceLocation s WHERE s.sourceType IN :types AND s.status = true")
    List<SourceLocation> findBySourceTypeInAndStatus(@Param("types") List<SourceType> types, boolean status);

    Optional<SourceLocation> findByReconFileConfigId(@Param("reconFileConfig") Long reconFileConfigId);

    @Query("""
       SELECT sl FROM SourceLocation sl
       JOIN FETCH sl.reconFileConfig fc
       JOIN FETCH fc.glMaintenance
    """)
    Page<SourceLocation> findAllWithGl(Pageable pageable);

    Optional<SourceLocation> findByUsernameAndSourceType(String username, SourceType sourceType);

    Optional<SourceLocation> findByReconFileConfig_GlMaintenance_ModuleType_Id(Long moduleTypeId);

    @Query("""
        SELECT DISTINCT new co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationFileConfigDTO(
            sl.localPath,
            fc.fileName,
            fc.fileDateFormat
        )
        FROM SourceLocation sl
        JOIN sl.reconFileConfig fc
        WHERE sl.status = true
          AND fc.glMaintenance.id IN :glMaintenanceIds
          AND fc.fileType = co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType.THIRDPARTY
          AND fc.sourceType = co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType.DESTINATION
          AND fc.deletedBy IS NULL
        ORDER BY sl.localPath, fc.fileName
        """)
    Set<SourceLocationFileConfigDTO> findDistinctThirdParty(Set<Long> glMaintenanceIds);

    @Query("""
        SELECT DISTINCT new co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationConfigDTO(
            sl.localPath,
            fc.fileDateFormat
        )
        FROM SourceLocation sl
        JOIN sl.reconFileConfig fc
        WHERE sl.status = true
          AND fc.glMaintenance.id IN :glMaintenanceIds
          AND fc.fileType = co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType.CORE
          AND fc.sourceType = co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType.SOURCE
          AND fc.deletedBy IS NULL
        ORDER BY sl.localPath
        """)
    Set<SourceLocationConfigDTO> findDistinctCore(Set<Long> glMaintenanceIds);

    @Query("SELECT s FROM SourceLocation s LEFT JOIN FETCH s.reconFileConfig WHERE s.id = :id")
    Optional<SourceLocation> findByIdWithFileConfig(@Param("id") Long id);

    Optional<SourceLocation> findByReconFileConfig_Id(Long fileConfigId);
    List<SourceLocation> findAllByReconFileConfig_Id(Long fileConfigId);
}

