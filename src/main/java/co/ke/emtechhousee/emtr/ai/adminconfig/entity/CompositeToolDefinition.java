package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A composite (canvas-authored) tool definition (Phase 3/4).
 *
 * <p>Unlike {@link ToolDefinition} — which represents exactly one endpoint operation — a
 * composite tool is the full n8n-style graph a user builds on the canvas. It is saved under a
 * single name and may contain a single node (a trivial atomic case) or many connected nodes.
 *
 * <h3>Graph shape</h3>
 * The graph is stored as JSON in {@link #graph} with the shape:
 * <pre>
 * {
 *   "nodes": [
 *     { "id": "start", "type": "start", ... },
 *     { "id": "n1", "type": "llm", "label": "LLM Resolver", "llmConfig": {...} },
 *     { "id": "n2", "type": "http", "httpMode": "inline|reference",
 *       "toolRef": "&lt;toolId&gt;", "http": { method, endpoint, pathVariables, ... } },
 *     { "id": "end", "type": "end" }
 *   ],
 *   "edges": [
 *     { "id": "e1", "sourceNodeId": "start", "targetNodeId": "n1", "type": "success" }
 *   ]
 * }
 * </pre>
 *
 * <p>The first non-start node must be an LLM Resolver node or an HTTP node — this is enforced in
 * the service on save.
 */
@Entity
@Table(name = "ai_composite_tool_definition", indexes = {
        @Index(name = "idx_composite_tool_composite_id", columnList = "composite_tool_id", unique = true),
        @Index(name = "idx_composite_tool_enabled", columnList = "enabled"),
        @Index(name = "idx_composite_tool_category", columnList = "category")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompositeToolDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    /**
     * Unique machine identifier, e.g. "onboard_and_approve_gl". Derived from the name on save
     * when not supplied explicitly.
     */
    @Column(name = "composite_tool_id", nullable = false, unique = true, length = 120)
    private String compositeToolId;

    /**
     * Human-readable name the user typed when saving the canvas.
     */
    @Column(nullable = false, length = 200)
    private String name;

    /**
     * Natural-language description the LLM reads to decide relevance (Phase 5 retrieval).
     */
    @Column(columnDefinition = "text")
    private String description;

    /**
     * Optional grouping category, consistent with atomic tools.
     */
    @Column(length = 50)
    private String category;

    /**
     * Comma-separated tags for filtering/search.
     */
    @Column(length = 500)
    private String tags;

    /**
     * The full canvas graph (nodes + edges) as JSON. See class javadoc for shape.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "graph", columnDefinition = "jsonb", nullable = false)
    private String graph;

    /**
     * Per-deployment enable/disable flag.
     */
    @Column(nullable = false)
    @Builder.Default
    private boolean enabled = true;

    @Column(name = "created_by", length = 150)
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (updatedAt == null) updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
