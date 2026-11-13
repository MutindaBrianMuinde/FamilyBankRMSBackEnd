package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.ToolDefinitionRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service for managing Tool Definitions (Phase 3).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ToolDefinitionService {

    private final ToolDefinitionRepository repository;
    private final ObjectMapper objectMapper;
    private final ToolRetrievalService toolRetrievalService;

    // ══════════════════════════════════════════════════════════════════════════
    // CRUD Operations
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Create a new tool definition.
     *
     * @throws IllegalArgumentException if toolId already exists
     */
    @Transactional
    public ToolDefinitionDto create(ToolDefinitionRequest request, String createdBy) {
        log.info("Creating tool definition: {}", request.getToolId());

        // Validate unique toolId
        if (repository.existsByToolId(request.getToolId())) {
            throw new IllegalArgumentException("Tool with ID '" + request.getToolId() + "' already exists");
        }

        ToolDefinition entity = ToolDefinition.builder()
                .toolId(request.getToolId())
                .name(request.getName())
                .description(request.getDescription())
                .category(request.getCategory())
                .tags(request.getTags())
                .httpMethod(request.getHttpMethod())
                .endpoint(request.getEndpoint())
                .pathVariables(toJson(request.getPathVariables()))
                .requestParameters(toJson(request.getRequestParameters()))
                .requestBody(toJson(request.getRequestBody()))
                .responseSchema(toJson(request.getResponseSchema()))
                .httpStatusMapping(toJson(request.getHttpStatusMapping()))
                .docId(request.getDocId())
                .enabled(request.getEnabled() != null ? request.getEnabled() : true)
                .createdBy(createdBy)
                .build();

        ToolDefinition saved = repository.save(entity);
        log.info("Created tool definition: id={}, toolId={}", saved.getId(), saved.getToolId());
        warnIfBlankDescription(saved);
        toolRetrievalService.indexAtomicToolAfterCommit(saved);

        return toDto(saved);
    }

    /**
     * Update an existing tool definition.
     *
     * @throws IllegalArgumentException if tool not found or toolId change conflicts
     */
    @Transactional
    public ToolDefinitionDto update(UUID id, ToolDefinitionRequest request) {
        log.info("Updating tool definition: id={}", id);

        ToolDefinition entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Tool definition not found: " + id));

        // Capture pre-update state so we only re-embed when the embedded text (name+description),
        // the enabled flag, or the toolId (rename) actually changes.
        String previousToolId = entity.getToolId();
        String previousName = entity.getName();
        String previousDescription = entity.getDescription();
        boolean previousEnabled = entity.isEnabled();

        // If toolId is being changed, validate uniqueness
        if (!entity.getToolId().equals(request.getToolId())) {
            if (repository.existsByToolId(request.getToolId())) {
                throw new IllegalArgumentException("Tool with ID '" + request.getToolId() + "' already exists");
            }
            entity.setToolId(request.getToolId());
        }

        entity.setName(request.getName());
        entity.setDescription(request.getDescription());
        entity.setCategory(request.getCategory());
        entity.setTags(request.getTags());
        entity.setHttpMethod(request.getHttpMethod());
        entity.setEndpoint(request.getEndpoint());
        entity.setPathVariables(toJson(request.getPathVariables()));
        entity.setRequestParameters(toJson(request.getRequestParameters()));
        entity.setRequestBody(toJson(request.getRequestBody()));
        entity.setResponseSchema(toJson(request.getResponseSchema()));
        entity.setHttpStatusMapping(toJson(request.getHttpStatusMapping()));
        entity.setDocId(request.getDocId());
        if (request.getEnabled() != null) {
            entity.setEnabled(request.getEnabled());
        }

        ToolDefinition saved = repository.save(entity);
        log.info("Updated tool definition: id={}, toolId={}", saved.getId(), saved.getToolId());

        boolean renamed = !previousToolId.equals(saved.getToolId());
        boolean embeddedTextChanged = !java.util.Objects.equals(previousName, saved.getName())
                || !java.util.Objects.equals(previousDescription, saved.getDescription());
        boolean enabledChanged = previousEnabled != saved.isEnabled();
        if (renamed || embeddedTextChanged || enabledChanged) {
            if (renamed) {
                toolRetrievalService.removeToolAfterCommit(previousToolId);
            }
            warnIfBlankDescription(saved);
            toolRetrievalService.indexAtomicToolAfterCommit(saved);
        }

        return toDto(saved);
    }

    /**
     * Get a tool definition by ID.
     */
    public Optional<ToolDefinitionDto> getById(UUID id) {
        return repository.findById(id).map(this::toDto);
    }

    /**
     * Get a tool definition by toolId (e.g., "create_currency").
     */
    public Optional<ToolDefinitionDto> getByToolId(String toolId) {
        return repository.findByToolId(toolId).map(this::toDto);
    }

    /**
     * All registered tool ids. Intended for diagnostics/tracing (e.g. explaining why a planned
     * tool id could not be resolved) — cheap single-column-ish read, not for hot paths.
     */
    public List<String> listToolIds() {
        return repository.findAll().stream().map(ToolDefinition::getToolId).toList();
    }

    /**
     * Delete a tool definition.
     */
    @Transactional
    public void delete(UUID id) {
        log.info("Deleting tool definition: id={}", id);
        ToolDefinition entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Tool definition not found: " + id));
        String toolId = entity.getToolId();
        repository.deleteById(id);
        toolRetrievalService.removeToolAfterCommit(toolId);
        log.info("Deleted tool definition: id={}, toolId={}", id, toolId);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // List Operations
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * List all tool definitions with category filter.
     */
    public ToolDefinitionListResponse listAll(String category, String search) {
        List<ToolDefinition> tools;

        if (search != null && !search.isBlank()) {
            tools = repository.searchByNameOrDescription(search.trim());
        } else if (category != null && !category.isBlank()) {
            tools = repository.findByCategory(category);
        } else {
            tools = repository.findAll();
        }

        List<ToolDefinitionSummary> summaries = tools.stream()
                .map(this::toSummary)
                .toList();

        List<String> categories = repository.findDistinctCategories();

        return ToolDefinitionListResponse.builder()
                .tools(summaries)
                .totalCount(summaries.size())
                .categories(categories)
                .build();
    }

    /**
     * Get enabled tools only (for planning/retrieval).
     */
    public List<ToolInfo> getEnabledTools() {
        return repository.findByEnabledTrue().stream()
                .map(this::toToolInfo)
                .toList();
    }

    /**
     * Get enabled tools by category.
     */
    public List<ToolInfo> getEnabledToolsByCategory(String category) {
        return repository.findByEnabledTrueAndCategory(category).stream()
                .map(this::toToolInfo)
                .toList();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Toggle Enabled
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Enable or disable a tool.
     */
    @Transactional
    public ToolDefinitionDto toggleEnabled(UUID id, boolean enabled) {
        log.info("Toggling tool enabled: id={}, enabled={}", id, enabled);

        ToolDefinition entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Tool definition not found: " + id));

        entity.setEnabled(enabled);
        ToolDefinition saved = repository.save(entity);

        log.info("Toggled tool enabled: id={}, toolId={}, enabled={}", 
                saved.getId(), saved.getToolId(), saved.isEnabled());

        toolRetrievalService.indexAtomicToolAfterCommit(saved);
        return toDto(saved);
    }

    /**
     * A tool with a blank description is persisted but never retrievable by the planner (the
     * description is the sole embedding relevance signal). Warn loudly at save time.
     */
    private void warnIfBlankDescription(ToolDefinition tool) {
        if (tool.isEnabled() && (tool.getDescription() == null || tool.getDescription().isBlank())) {
            log.warn("Atomic tool '{}' saved with a blank description — it will NOT be discoverable by the planner "
                    + "until a description is added.", tool.getToolId());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // DTO Conversions
    // ══════════════════════════════════════════════════════════════════════════

    private ToolDefinitionDto toDto(ToolDefinition entity) {
        return ToolDefinitionDto.builder()
                .id(entity.getId())
                .toolId(entity.getToolId())
                .name(entity.getName())
                .description(entity.getDescription())
                .category(entity.getCategory())
                .tags(entity.getTags())
                .httpMethod(entity.getHttpMethod())
                .endpoint(entity.getEndpoint())
                .pathVariables(fromJson(entity.getPathVariables(), new TypeReference<List<PathVariable>>() {}))
                .requestParameters(fromJson(entity.getRequestParameters(), new TypeReference<List<RequestParameter>>() {}))
                .requestBody(fromJson(entity.getRequestBody(), new TypeReference<RequestBody>() {}))
                .responseSchema(fromJson(entity.getResponseSchema(), new TypeReference<ResponseSchema>() {}))
                .httpStatusMapping(fromJson(entity.getHttpStatusMapping(), new TypeReference<HttpStatusMapping>() {}))
                .docId(entity.getDocId())
                .enabled(entity.isEnabled())
                .createdBy(entity.getCreatedBy())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private ToolDefinitionSummary toSummary(ToolDefinition entity) {
        return ToolDefinitionSummary.builder()
                .id(entity.getId())
                .toolId(entity.getToolId())
                .name(entity.getName())
                .description(entity.getDescription())
                .category(entity.getCategory())
                .httpMethod(entity.getHttpMethod())
                .endpoint(entity.getEndpoint())
                .enabled(entity.isEnabled())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private ToolInfo toToolInfo(ToolDefinition entity) {
        return ToolInfo.builder()
                .id(entity.getId())
                .toolId(entity.getToolId())
                .name(entity.getName())
                .description(entity.getDescription())
                .category(entity.getCategory())
                .httpMethod(entity.getHttpMethod())
                .endpoint(entity.getEndpoint())
                .pathVariables(fromJson(entity.getPathVariables(), new TypeReference<List<PathVariable>>() {}))
                .requestParameters(fromJson(entity.getRequestParameters(), new TypeReference<List<RequestParameter>>() {}))
                .requestBody(fromJson(entity.getRequestBody(), new TypeReference<RequestBody>() {}))
                .responseSchema(fromJson(entity.getResponseSchema(), new TypeReference<ResponseSchema>() {}))
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // JSON Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private String toJson(Object obj) {
        if (obj == null) return null;
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize to JSON: {}", e.getMessage());
            throw new RuntimeException("JSON serialization failed", e);
        }
    }

    private <T> T fromJson(String json, TypeReference<T> typeRef) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, typeRef);
        } catch (JsonProcessingException e) {
            log.error("Failed to deserialize JSON: {}", e.getMessage());
            return null;
        }
    }
}
