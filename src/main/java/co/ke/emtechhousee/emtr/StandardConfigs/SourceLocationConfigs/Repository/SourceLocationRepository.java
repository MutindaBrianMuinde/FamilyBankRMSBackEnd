package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiAttribute;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiHeader;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SourceLocationRepository extends JpaRepository<SourceLocation, Long> {

    Page<SourceLocation> findByStatus(Boolean status, Pageable pageable);

    List<SourceLocation> findByReconFileConfigId(Long reconFileConfigId);

    Page<SourceLocation> findBySourceType(SourceType sourceType, Pageable pageable);

    @Query("SELECT sl FROM SourceLocation sl WHERE " +
            "LOWER(sl.hostname) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.sourceType) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.reconFileConfig.code) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(sl.reconFileConfig.fileName) LIKE LOWER(CONCAT('%', :query, '%'))")
    Page<SourceLocation> search(@Param("query") String query, Pageable pageable);
}

