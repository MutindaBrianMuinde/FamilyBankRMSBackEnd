package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MatchingConfigRepository extends JpaRepository<MatchingConfig, Long> {
    
    List<MatchingConfig> findByStatus(Boolean status);
    
    Optional<MatchingConfig> findByIdAndStatus(Long id, Boolean status);
    
    List<MatchingConfig> findByGlMaintenanceId(Long glMaintenanceId);
    
    boolean existsByMatchingConfigName(String matchingConfigName);
}