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
 * A callable tool definition in the agent registry (Phase 3).
 *
 * <p>Each tool represents a single controller endpoint operation in an OpenAPI-style format.
 * The definition contains enough context for {@code AgentImplementation} to construct and
 * invoke the endpoint without hardcoded Java code.
 *
 * <h3>Design Principles</h3>
 * <ul>
 *   <li>One tool = one endpoint operation (not a composite workflow)</li>
 *   <li>OpenAPI-style representation for portability</li>
 *   <li>Admin-configurable without code changes</li>
 *   <li>Per-deployment enable/disable toggle</li>
 * </ul>
 *
 * <h3>Execution Contract</h3>
 * The stored definition must be sufficient for AgentImplementation to:
 * <ol>
 *   <li>Construct the endpoint URL</li>
 *   <li>Substitute path variables</li>
 *   <li>Construct request parameters</li>
 *   <li>Construct the request body</li>
 *   <li>Issue the request using the configured HTTP method</li>
 *   <li>Use the requesting user's existing auth context</li>
 *   <li>Interpret the response using configured status mapping</li>
 * </ol>
 */
@Entity
@Table(name = "ai_tool_definition", indexes = {
        @Index(name = "idx_tool_definition_tool_id", columnList = "tool_id", unique = true),
        @Index(name = "idx_tool_definition_enabled", columnList = "enabled"),
        @Index(name = "idx_tool_definition_category", columnList = "category")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    /**
     * Unique identifier for the tool, e.g. "create_currency", "search_gl".
     * Used in composite tool definitions and execution logs.
     */
    @Column(name = "tool_id", nullable = false, unique = true, length = 100)
    private String toolId;

    /**
     * Human-readable name for display in the admin UI.
     */
    @Column(nullable = false, length = 200)
    private String name;

    /**
     * Natural-language description the LLM reads to decide tool relevance.
     * Must be editable without redeploy. Should explain what the tool does,
     * when to use it, and what parameters it expects.
     */
    @Column(nullable = false, columnDefinition = "text")
    private String description;

    /**
     * Category for grouping tools in the UI and for retrieval filtering.
     * E.g., "currency", "gl", "reconciliation", "file", "user".
     */
    @Column(length = 50)
    private String category;

    /**
     * Comma-separated tags for additional filtering/search.
     */
    @Column(length = 500)
    private String tags;

    // ══════════════════════════════════════════════════════════════════════════
    // HTTP Request Definition
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * HTTP method: GET, POST, PUT, PATCH, DELETE.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "http_method", nullable = false, length = 10)
    private HttpMethod httpMethod;

    /**
     * The controller endpoint path, including path-variable placeholders.
     * E.g., "/api/v1/currencies/{id}" or "/api/v1/gl/search".
     */
    @Column(nullable = false, length = 500)
    private String endpoint;

    /**
     * Path variable definitions as JSON array.
     * Each element: { "name": "id", "type": "uuid", "required": true, "description": "..." }
     *
     * <pre>
     * [
     *   {"name": "id", "type": "uuid", "required": true, "description": "Currency ID"}
     * ]
     * </pre>
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "path_variables", columnDefinition = "jsonb")
    private String pathVariables;

    /**
     * Query/request parameters as JSON array.
     * Each element: { "name": "...", "type": "...", "required": bool, "default": "...", "example": "..." }
     *
     * <pre>
     * [
     *   {"name": "page", "type": "integer", "required": false, "default": "0"},
     *   {"name": "size", "type": "integer", "required": false, "default": "20"},
     *   {"name": "search", "type": "string", "required": false}
     * ]
     * </pre>
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "request_parameters", columnDefinition = "jsonb")
    private String requestParameters;

    /**
     * Request body definition as JSON object.
     * Includes contentType and fields schema.
     *
     * <pre>
     * {
     *   "contentType": "application/json",
     *   "fields": [
     *     {"name": "code", "type": "string", "required": true, "description": "Currency code", "example": "USD"},
     *     {"name": "name", "type": "string", "required": true, "description": "Currency name"},
     *     {"name": "symbol", "type": "string", "required": false}
     *   ]
     * }
     * </pre>
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "request_body", columnDefinition = "jsonb")
    private String requestBody;

    // ══════════════════════════════════════════════════════════════════════════
    // HTTP Response Definition
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Response schema definition as JSON object.
     * Describes expected response structure for parameter binding in composite tools.
     *
     * <pre>
     * {
     *   "fields": [
     *     {"name": "id", "type": "uuid", "description": "Created resource ID"},
     *     {"name": "code", "type": "string"},
     *     {"name": "createdAt", "type": "datetime"}
     *   ]
     * }
     * </pre>
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_schema", columnDefinition = "jsonb")
    private String responseSchema;

    /**
     * HTTP status code mapping configuration.
     * Defines how to interpret the response status from different response conventions.
     *
     * <pre>
     * {
     *   "successCodes": [200, 201],
     *   "statusField": "code",           // or "statusCode", "statuscode", null for HTTP status
     *   "messageField": "message",
     *   "dataField": "data"              // where the actual response payload lives
     * }
     * </pre>
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "http_status_mapping", columnDefinition = "jsonb")
    private String httpStatusMapping;

    // ══════════════════════════════════════════════════════════════════════════
    // Documentation Link
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Link to the KB chunk documenting this endpoint.
     * Used for error recovery context in Phase 8.
     */
    @Column(name = "doc_id", length = 200)
    private String docId;

    // ══════════════════════════════════════════════════════════════════════════
    // Lifecycle
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Per-deployment enable/disable flag.
     * Disabled tools are not returned in tool retrieval for planning.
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

    /**
     * HTTP methods supported for tool definitions.
     */
    public enum HttpMethod {
        GET, POST, PUT, PATCH, DELETE
    }
}
