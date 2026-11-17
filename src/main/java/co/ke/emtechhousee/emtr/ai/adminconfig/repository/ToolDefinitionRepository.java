package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link ToolDefinition} entities.
 */
@Repository
public interface ToolDefinitionRepository extends JpaRepository<ToolDefinition, UUID> {

    /**
     * Find a tool by its unique toolId (e.g., "create_currency").
     */
    Optional<ToolDefinition> findByToolId(String toolId);

    /**
     * Check if a toolId already exists (for validation).
     */
    boolean existsByToolId(String toolId);

    /**
     * Find all enabled tools (for planning/retrieval).
     */
    List<ToolDefinition> findByEnabledTrue();

    /**
     * Find enabled tools by category.
     */
    List<ToolDefinition> findByEnabledTrueAndCategory(String category);

    /**
     * Find tools by category (including disabled).
     */
    List<ToolDefinition> findByCategory(String category);

    /**
     * Search tools by name or description containing text (case-insensitive).
     */
    @Query("SELECT t FROM ToolDefinition t WHERE " +
           "LOWER(t.name) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(t.description) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(t.toolId) LIKE LOWER(CONCAT('%', :search, '%'))")
    List<ToolDefinition> searchByNameOrDescription(@Param("search") String search);

    /**
     * Get distinct categories for filtering UI.
     */
    @Query("SELECT DISTINCT t.category FROM ToolDefinition t WHERE t.category IS NOT NULL ORDER BY t.category")
    List<String> findDistinctCategories();

    /**
     * Count enabled tools (for dashboard/stats).
     */
    long countByEnabledTrue();
}
