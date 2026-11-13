package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.CompositeToolDefinition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link CompositeToolDefinition} entities (canvas-authored tools).
 */
@Repository
public interface CompositeToolDefinitionRepository extends JpaRepository<CompositeToolDefinition, UUID> {

    Optional<CompositeToolDefinition> findByCompositeToolId(String compositeToolId);

    boolean existsByCompositeToolId(String compositeToolId);

    List<CompositeToolDefinition> findByEnabledTrue();

    List<CompositeToolDefinition> findByCategory(String category);

    @Query("SELECT c FROM CompositeToolDefinition c WHERE " +
           "LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(c.description) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(c.compositeToolId) LIKE LOWER(CONCAT('%', :search, '%'))")
    List<CompositeToolDefinition> searchByNameOrDescription(@Param("search") String search);

    @Query("SELECT DISTINCT c.category FROM CompositeToolDefinition c WHERE c.category IS NOT NULL ORDER BY c.category")
    List<String> findDistinctCategories();
}
