package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ModuleTypeRepo extends JpaRepository<ModuleType, Long> {
    Optional<ModuleType> findByModuleName(String moduleName);
    
    /**
     * Find the first module with a specific ReconType.
     * Used to get the FLOAT module regardless of its name.
     */
    Optional<ModuleType> findFirstByReconType(ReconType reconType);
    
    /**
     * Find all modules with a specific ReconType.
     */
    List<ModuleType> findAllByReconType(ReconType reconType);

    @EntityGraph(attributePaths = {"glMaintenances", "glMaintenances.currencies", "subsidiary"})
    List<ModuleType> findAllByStatusTrueAndProcessType(ModuleType.ProcessType processType);

    @Query("SELECT s FROM ModuleType s WHERE " +
            "LOWER(s.moduleName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(s.createdBy) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(s.updatedBy) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<ModuleType> findBySearch(String keyword, Pageable pageable);

    @EntityGraph(attributePaths = {"glMaintenances", "glMaintenances.currencies"})
    @NonNull
    @Override
    Optional<ModuleType> findById(@NonNull Long id);

    @EntityGraph(attributePaths = {"glMaintenances", "glMaintenances.currencies"})
    @NonNull
    @Override
    Page<ModuleType> findAll(@NonNull Pageable pageable);
//
//    @Query("""
//    SELECT m FROM ModuleType m
//    LEFT JOIN PolicyModule pm ON pm.moduleType = m
//    WHERE (:policyId IS NULL OR pm.policiesConfig.id IN :policyId)
//    AND (:reconType IS NULL OR m.reconType = :reconType)
//    """)
//    Page<ModuleType> searchModulesByPolicies(@Param("policyId") List<Long> policyId, @Param("reconType") ReconType reconType, Pageable pageable);



    @Query("""
SELECT m FROM ModuleType m
WHERE (:reconType IS NULL OR m.reconType = :reconType)
AND (
    :policyId IS NULL
    OR EXISTS (
        SELECT 1 FROM PolicyModule pm
        WHERE pm.moduleType = m
        AND pm.policiesConfig.id IN :policyId
    )
)
""")
    Page<ModuleType> searchModulesByPolicies(
            @Param("policyId") List<Long> policyId,
            @Param("reconType") ReconType reconType,
            Pageable pageable);

    boolean existsByIdAndCreditAmortizationEnabledTrue(Long id);

}
