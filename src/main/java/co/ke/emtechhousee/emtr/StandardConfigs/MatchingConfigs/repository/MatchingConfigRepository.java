package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MatchingConfigRepository extends JpaRepository<MatchingConfig, Long> {
    
    List<MatchingConfig> findByStatus(Boolean status);

    Optional<MatchingConfig> findByIdAndStatus(Long id, Boolean status);
    
    Optional<MatchingConfig> findByMatchingConfigName(String matchingConfigName);
    
    List<MatchingConfig> findByGlMaintenanceId(Long glMaintenanceId);

    List<MatchingConfig> findByGlMaintenanceIdAndStatus(Long glMaintenanceId, Boolean status);

    boolean existsByMatchingConfigName(String matchingConfigName);
    
    @Query("SELECT mc FROM MatchingConfig mc WHERE " +
           "mc.deletedBy IS NULL AND (" +
           "LOWER(mc.matchingConfigName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(mc.sourceA) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(mc.sourceB) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(mc.glMaintenance.glName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(mc.glMaintenance.glNumber) LIKE LOWER(CONCAT('%', :keyword, '%')))")
    Page<MatchingConfig> search(@Param("keyword") String keyword, Pageable pageable);

}