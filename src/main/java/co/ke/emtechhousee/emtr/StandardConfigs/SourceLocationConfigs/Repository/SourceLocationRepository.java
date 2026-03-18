package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationResponse;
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

@Repository
public interface SourceLocationRepository extends JpaRepository<SourceLocation, Long> {

    Page<SourceLocation> findByStatus(Boolean status, Pageable pageable);

    List<SourceLocation> findAllByReconFileConfigId(Long reconFileConfigId);

    List<SourceLocation> findBySourceType(SourceType sourceType);

    @Query("SELECT sl FROM SourceLocation sl WHERE " +
            "LOWER(sl.hostname) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.sourceType) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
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

}

