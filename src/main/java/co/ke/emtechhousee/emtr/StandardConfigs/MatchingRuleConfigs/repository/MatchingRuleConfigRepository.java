package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MatchingRuleConfigRepository extends JpaRepository<MatchingRuleConfig, Long> {
    
    List<MatchingRuleConfig> findByStatus(Boolean status);
    
    Optional<MatchingRuleConfig> findByIdAndStatus(Long id, Boolean status);
    
    List<MatchingRuleConfig> findByMatchingConfigId(Long matchingConfigId);
    
    List<MatchingRuleConfig> findByMatchingConfigIdAndStatus(Long matchingConfigId, Boolean status);
    
    @Query("SELECT m FROM MatchingRuleConfig m WHERE m.matchingConfig.id = ?1 ORDER BY m.priority ASC")
    List<MatchingRuleConfig> findByMatchingConfigIdOrderByPriorityAsc(Long matchingConfigId);
    
    boolean existsByMatchingRuleNameAndMatchingConfigId(String matchingRuleName, Long matchingConfigId);
    
    @Query("SELECT MAX(m.priority) FROM MatchingRuleConfig m WHERE m.matchingConfig.id = ?1")
    Integer findMaxPriorityByMatchingConfigId(Long matchingConfigId);
}