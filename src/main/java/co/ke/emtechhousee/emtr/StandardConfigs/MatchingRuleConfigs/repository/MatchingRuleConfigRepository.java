package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MatchingRuleConfigRepository extends JpaRepository<MatchingRuleConfig, Long> {
    
    List<MatchingRuleConfig> findByStatus(Boolean status);
    
    List<MatchingRuleConfig> findByMatchingConfigId(Long matchingConfigId);
    
    List<MatchingRuleConfig> findByMatchingConfigIdOrderByPriorityAsc(Long matchingConfigId);
    
    Optional<MatchingRuleConfig> findByMatchingRuleName(String matchingRuleName);
    
    boolean existsByMatchingRuleName(String matchingRuleName);

    Page<MatchingRuleConfig> findByDeletedByIsNull(Pageable pageable);

    @Query("SELECT mrc FROM MatchingRuleConfig mrc WHERE " +
           "mrc.deletedBy IS NULL AND (" +
           "LOWER(mrc.matchingRuleName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(mrc.matchingConfig.matchingConfigName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "CAST(mrc.priority AS string) LIKE CONCAT('%', :keyword, '%'))")
    Page<MatchingRuleConfig> search(@Param("keyword") String keyword, Pageable pageable);
    
    @Query("SELECT mrc FROM MatchingRuleConfig mrc WHERE mrc.id = :id AND mrc.deletedBy IS NULL")
    Optional<MatchingRuleConfig> findByIdAndNotDeleted(@Param("id") Long id);


    @Query("select mrc from MatchingRuleConfig mrc join fetch mrc.matchingConfig mc where mc.moduleType.id = :moduleTypeId and mc.status = true and mrc.status = true order by mrc.priority asc, mrc.id asc")
    List<MatchingRuleConfig>findActiveRulesByModuleTypeOrderByPriorityAsc(Long moduleTypeId);
}