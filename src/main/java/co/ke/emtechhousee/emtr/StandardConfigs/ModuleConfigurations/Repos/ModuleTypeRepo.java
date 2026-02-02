package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface ModuleTypeRepo extends JpaRepository<ModuleType, Long> {
        Optional<ModuleType> findByModuleName(String moduleName);

    @Query("SELECT s FROM ModuleType s WHERE " +
            "LOWER(s.moduleName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(s.createdBy) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(s.updatedBy) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<ModuleType> findBySearch(String keyword, Pageable pageable);

    @EntityGraph(attributePaths = {"glMaintenances", "glMaintenances.currency"})
    @NonNull
    @Override
    Optional<ModuleType> findById(@NonNull Long id);

    @EntityGraph(attributePaths = {"glMaintenances", "glMaintenances.currency"})
    @NonNull
    @Override
    Page<ModuleType> findAll(@NonNull Pageable pageable);




}
