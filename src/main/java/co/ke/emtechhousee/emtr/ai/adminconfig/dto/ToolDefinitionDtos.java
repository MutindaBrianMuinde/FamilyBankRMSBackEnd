package co.ke.emtechhousee.emtr.ai.adminconfig.dto;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * DTOs for Tool Definition operations (Phase 3).
 */
public final class ToolDefinitionDtos {

    private ToolDefinitionDtos() {}

    // ══════════════════════════════════════════════════════════════════════════
    // Schema Types (nested within tool definition)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * A path variable definition in an endpoint.
     * E.g., for "/api/v1/currencies/{id}", the path variable is "id".
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PathVariable {
        private String name;
        private String type;        // string, uuid, integer, etc.
        private boolean required;
        private String defaultValue;
        private String description;
    }

    /**
     * A query/request parameter definition.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RequestParameter {
        private String name;
        private String type;
        private boolean required;
        private String defaultValue;
        private String example;
        private String description;
    }

    /**
     * A field in the request body or response schema.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SchemaField {
        private String name;
        private String type;        // string, integer, boolean, array, object, uuid, datetime
        private boolean required;
        private String defaultValue;
        private String description;
        private String example;
        private List<SchemaField> nestedFields;  // For object/array types
    }

    /**
     * Request body definition including content type and field schema.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RequestBody {
        private String contentType;  // application/json, multipart/form-data, etc.
        private List<SchemaField> fields;
    }

    /**
     * Response schema definition.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ResponseSchema {
        private List<SchemaField> fields;
    }

    /**
     * HTTP status mapping configuration.
     * Defines how to interpret the response status from different conventions.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class HttpStatusMapping {
        private List<Integer> successCodes;  // e.g., [200, 201]
        private String statusField;          // "code", "statusCode", "statuscode", or null for HTTP status
        private String messageField;         // Where error/success message lives
        private String dataField;            // Where the actual response payload lives (e.g., "data", "result")
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Request DTOs
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Request DTO for creating or updating a tool definition.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolDefinitionRequest {
        private String toolId;
        private String name;
        private String description;
        private String category;
        private String tags;
        private ToolDefinition.HttpMethod httpMethod;
        private String endpoint;
        private List<PathVariable> pathVariables;
        private List<RequestParameter> requestParameters;
        private RequestBody requestBody;
        private ResponseSchema responseSchema;
        private HttpStatusMapping httpStatusMapping;
        private String docId;
        private Boolean enabled;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Response DTOs
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Response DTO for tool definition (full detail).
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolDefinitionDto {
        private UUID id;
        private String toolId;
        private String name;
        private String description;
        private String category;
        private String tags;
        private ToolDefinition.HttpMethod httpMethod;
        private String endpoint;
        private List<PathVariable> pathVariables;
        private List<RequestParameter> requestParameters;
        private RequestBody requestBody;
        private ResponseSchema responseSchema;
        private HttpStatusMapping httpStatusMapping;
        private String docId;
        private boolean enabled;
        private String createdBy;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    /**
     * Summary DTO for tool list views (lighter weight).
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolDefinitionSummary {
        private UUID id;
        private String toolId;
        private String name;
        private String description;
        private String category;
        private ToolDefinition.HttpMethod httpMethod;
        private String endpoint;
        private boolean enabled;
        private LocalDateTime updatedAt;
    }

    /**
     * Response wrapper for paginated tool list.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolDefinitionListResponse {
        private List<ToolDefinitionSummary> tools;
        private long totalCount;
        private List<String> categories;  // For filter dropdown
    }

    /**
     * Minimal tool info for canvas/planning display.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolInfo {
        private UUID id;
        private String toolId;
        private String name;
        private String description;
        private String category;
        private ToolDefinition.HttpMethod httpMethod;
        private String endpoint;
        // Include schemas for canvas parameter binding
        private List<PathVariable> pathVariables;
        private List<RequestParameter> requestParameters;
        private RequestBody requestBody;
        private ResponseSchema responseSchema;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Toggle Request
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Request DTO for enabling/disabling a tool.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToggleEnabledRequest {
        private boolean enabled;
    }
}
