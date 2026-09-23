package co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@Repository
public interface FileConfigRepository extends JpaRepository<FileConfig, Long> {

    @Query("SELECT f FROM FileConfig f WHERE f.glMaintenance.id = :glMaintenanceId AND f.deletedBy IS NULL")
    List<FileConfig> findByGlMaintenanceId(@Param("glMaintenanceId") Long glMaintenanceId);

    @Query("SELECT f FROM FileConfig f WHERE f.glMaintenance.moduleType.id = :moduleTypeId AND f.deletedBy IS NULL")
    List<FileConfig> findByModuleTypeId(@Param("moduleTypeId") Long moduleTypeId);

    @Query("SELECT f FROM FileConfig f WHERE f.fileType = :fileType AND f.deletedBy IS NULL")
    List<FileConfig> findByFileType(@Param("fileType") FileType fileType);

    @Query("SELECT f FROM FileConfig f WHERE f.status = :status AND f.deletedBy IS NULL")
    List<FileConfig> findByStatus(@Param("status") Boolean status);

    @Query("SELECT f FROM FileConfig f LEFT JOIN FETCH f.glMaintenance WHERE f.deletedBy IS NULL")
    List<FileConfig> findAllActive();

    @Query("SELECT f FROM FileConfig f LEFT JOIN FETCH f.glMaintenance WHERE f.id = :id AND f.deletedBy IS NULL")
    Optional<FileConfig> findByIdAndNotDeleted(@Param("id") Long id);

    @Query("""
    SELECT f FROM FileConfig f
    LEFT JOIN f.glMaintenance gl
    WHERE f.deletedBy IS NULL AND (
        LOWER(gl.glName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
        LOWER(gl.glNumber) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
        LOWER(gl.statementAccountNumber) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
        LOWER(gl.moduleType.moduleName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
        LOWER(f.fileName) LIKE LOWER(CONCAT('%', :keyword, '%'))
    )
    """)
    Page<FileConfig> search(@Param("keyword") String keyword, Pageable pageable);

    @Query("SELECT f FROM FileConfig f WHERE f.glMaintenance.id = :glMaintenanceId AND f.fileType = :fileType")
    Optional<FileConfig> findByGlMaintenanceIdAndFileType(@Param("glMaintenanceId") Long glMaintenanceId, @Param("fileType") FileType fileType);

    @Query("SELECT f FROM FileConfig f WHERE f.id = :fileConfigId AND f.glMaintenance.id = :glMaintenanceId AND f.sourceType = :sourceType AND f.deletedBy IS NULL")
    Optional<FileConfig> findByFileConfigIdAndGlMaintenanceIdAndFileType(@Param("fileConfigId") Long fileConfigId, @Param("glMaintenanceId") Long glMaintenanceId, @Param("sourceType") SourceType sourceType);

    @Query("SELECT f FROM FileConfig f WHERE f.glMaintenance.id = :glMaintenanceId AND f.sourceType = :sourceType AND f.deletedBy IS NULL")
    List<FileConfig> findAllByGlMaintenanceIdAndFileType(@Param("glMaintenanceId") Long glMaintenanceId, @Param("sourceType") SourceType sourceType);
    @Query("""
                SELECT fc.glMaintenance.id
                FROM FileConfig fc
                WHERE fc.glMaintenance.id IN :glMaintenanceIds
                  AND fc.sourceType = :sourceType
                  AND fc.fileName IS NOT NULL
                  AND TRIM(fc.fileName) <> ''
                ORDER BY fc.id ASC
            """)
    Optional<Long> findFirstGlMaintenanceIdBySourceType(Set<Long> glMaintenanceIds, SourceType sourceType);

    @Query("""
                SELECT fc
                FROM FileConfig fc
                WHERE fc.id IN (
                    SELECT MIN(f.id)
                    FROM FileConfig f
                    WHERE f.glMaintenance.id IN :glMaintenanceIds
                    AND f.fileType = :fileType
                    AND f.sourceType = :sourceType
                    AND f.deletedBy IS NULL
                    GROUP BY f.fileName
                )
            """)
    List<FileConfig> findDistinctByFileNameAmongMatching(
            Set<Long> glMaintenanceIds,
            FileType fileType,
            SourceType sourceType
    );

    Optional<FileConfig> findByGlMaintenanceIdAndSourceType(Long glMaintenanceId, SourceType sourceType);

    List<FileConfig> findAllByGlMaintenanceIdAndSourceType(Long glMaintenanceId, SourceType sourceType);

    boolean existsByFileNameAndFileTypeAndSession(
            String fileName, FileType fileType, ModuleSession session
    );

    boolean existsByFileNameAndFileTypeAndIdNot(
            String fileName,
            FileType fileType,
            Long id
    );

    List<FileConfig> findAllByGlMaintenanceIdAndSourceTypeAndSession_IdAndStatusOrderByIdAsc(Long glMaintenanceId, SourceType sourceType, Long sessionId, Boolean status);

    List<FileConfig> findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatus(Long glMaintenanceId, SourceType sourceType, Boolean status);
    List<FileConfig> findAllByGlMaintenanceIdAndSourceTypeAndSession_IdAndStatusOrderBySession_SessionOrderAsc(Long glMaintenanceId, SourceType sourceType, Long sessionId, Boolean status);
    List<FileConfig> findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatusOrderBySession_SessionOrderAsc(Long glMaintenanceId, SourceType sourceType, Boolean status);

    boolean existsByFileNameAndFileTypeAndSessionAndIdNot(
        String fileName,
        FileType fileType,
        ModuleSession session,
        Long id
    );

    boolean existsByFileNameAndFileTypeAndSessionIsNullAndIdNot(
            String fileName,
            FileType fileType,
            Long id
    );

    boolean existsByGlMaintenanceIdAndFileNameAndFileTypeAndSessionIsNullAndIdNot(
        Long glMaintenanceId,
        String fileName,
        FileType fileType,
        Long id
    );

    boolean existsByFileNameAndFileTypeAndSessionIsNull(String fileName, FileType fileType);


   @Query("""
    SELECT fc FROM FileConfig fc
    JOIN fc.glMaintenance gl
    WHERE gl.moduleType.id = :moduleTypeId
      AND gl.moduleType.scanCoreFiles = true
      AND fc.status = true
          AND fc.fileType = :fileType
    """)
    List<FileConfig> findScanEnabledByModuleType(@Param("moduleTypeId") Long moduleTypeId, @Param("fileType") FileType fileType);


}
