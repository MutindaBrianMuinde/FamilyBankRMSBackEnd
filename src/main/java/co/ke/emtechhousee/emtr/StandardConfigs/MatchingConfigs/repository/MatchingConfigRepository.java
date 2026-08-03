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
    
    List<MatchingConfig> findByModuleTypeId(Long moduleTypeId);

    List<MatchingConfig> findByModuleTypeIdAndStatus(Long moduleTypeId, Boolean status);

    Page<MatchingConfig> findByDeletedByIsNull(Pageable pageable);

    boolean existsByMatchingConfigName(String matchingConfigName);

    @Query("SELECT mc FROM MatchingConfig mc WHERE mc.id = :id AND mc.deletedBy IS NULL")
    Optional<MatchingConfig> findByIdAndNotDeleted(@Param("id") Long id);

    @Query("""
       SELECT mc FROM MatchingConfig mc 
       WHERE mc.deletedBy IS NULL 
       AND (LOWER(mc.matchingConfigName) LIKE LOWER(CONCAT('%', :keyword, '%')) 
       OR LOWER(mc.moduleType.moduleName) LIKE LOWER(CONCAT('%', :keyword, '%')))
       """)
    Page<MatchingConfig> search(@Param("keyword") String keyword, Pageable pageable);

    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM MatchingConfig m WHERE m.matchingConfigName = :name AND m.moduleType.id = :moduleTypeId AND m.deletedBy IS NULL")
    boolean existsByMatchingConfigNameAndModuleTypeId(@Param("name") String name, @Param("moduleTypeId") Long moduleTypeId);

    Optional<MatchingConfig> findWithChildrenById(Long id);

    boolean existsByModuleTypeIdAndDeletedByIsNull(Long moduleTypeId);


    @Query("SELECT mc FROM MatchingConfig mc LEFT JOIN FETCH mc.duplicateKeysIdentifier d LEFT JOIN FETCH d.sourceColumns WHERE mc.id = :id")
    Optional<MatchingConfig> findByModuleType_id(Long id);

}