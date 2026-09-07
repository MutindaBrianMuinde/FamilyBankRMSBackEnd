package co.ke.emtechhousee.emtr.ai.adminconfig.controller;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToggleEnabledRequest;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToolDefinitionDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToolDefinitionListResponse;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToolDefinitionRequest;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToolInfo;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolDefinitionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * REST Controller for Tool Definition management (Phase 3).
 *
 * <p>Provides CRUD operations for the tool registry, enabling admins to configure
 * callable tools without code changes. Each tool represents a single controller
 * endpoint operation in an OpenAPI-style format.
 */
@RestController
@RequestMapping("/api/v1/ai/tools")
@RequiredArgsConstructor
@Slf4j
public class ToolDefinitionController {

    private final ToolDefinitionService toolDefinitionService;

    // ══════════════════════════════════════════════════════════════════════════
    // CRUD Endpoints
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Create a new tool definition.
     */
    @PostMapping
    public ResponseEntity<?> create(
            @RequestBody ToolDefinitionRequest request,
            Authentication authentication) {
        try {
            String createdBy = authentication != null ? authentication.getName() : "system";
            ToolDefinitionDto created = toolDefinitionService.create(request, createdBy);
            log.info("Tool definition created: toolId={}, by={}", created.getToolId(), createdBy);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (IllegalArgumentException e) {
            log.warn("Failed to create tool definition: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of(
                    "error", e.getMessage(),
                    "code", "TOOL_CREATE_FAILED"
            ));
        }
    }

    /**
     * Update an existing tool definition.
     */
    @PutMapping("/{id}")
    public ResponseEntity<?> update(
            @PathVariable UUID id,
            @RequestBody ToolDefinitionRequest request) {
        try {
            ToolDefinitionDto updated = toolDefinitionService.update(id, request);
            log.info("Tool definition updated: id={}, toolId={}", id, updated.getToolId());
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            log.warn("Failed to update tool definition: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of(
                    "error", e.getMessage(),
                    "code", "TOOL_UPDATE_FAILED"
            ));
        }
    }

    /**
     * Get a tool definition by ID.
     */
    @GetMapping("/{id}")
    public ResponseEntity<?> getById(@PathVariable UUID id) {
        return toolDefinitionService.getById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Get a tool definition by toolId (e.g., "create_currency").
     */
    @GetMapping("/by-tool-id/{toolId}")
    public ResponseEntity<?> getByToolId(@PathVariable String toolId) {
        return toolDefinitionService.getByToolId(toolId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Delete a tool definition.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable UUID id) {
        try {
            toolDefinitionService.delete(id);
            log.info("Tool definition deleted: id={}", id);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            log.warn("Failed to delete tool definition: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of(
                    "error", e.getMessage(),
                    "code", "TOOL_DELETE_FAILED"
            ));
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // List Endpoints
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * List all tool definitions with optional filters.
     */
    @GetMapping
    public ResponseEntity<ToolDefinitionListResponse> listAll(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String search) {
        ToolDefinitionListResponse response = toolDefinitionService.listAll(category, search);
        return ResponseEntity.ok(response);
    }

    /**
     * Get enabled tools only (for planning UI/canvas).
     */
    @GetMapping("/enabled")
    public ResponseEntity<List<ToolInfo>> getEnabledTools(
            @RequestParam(required = false) String category) {
        List<ToolInfo> tools = category != null && !category.isBlank()
                ? toolDefinitionService.getEnabledToolsByCategory(category)
                : toolDefinitionService.getEnabledTools();
        return ResponseEntity.ok(tools);
    }

    /**
     * Get distinct categories for filter dropdown.
     */
    @GetMapping("/categories")
    public ResponseEntity<List<String>> getCategories() {
        ToolDefinitionListResponse response = toolDefinitionService.listAll(null, null);
        return ResponseEntity.ok(response.getCategories());
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Toggle Enabled
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Enable or disable a tool.
     */
    @PatchMapping("/{id}/enabled")
    public ResponseEntity<?> toggleEnabled(
            @PathVariable UUID id,
            @RequestBody ToggleEnabledRequest request) {
        try {
            ToolDefinitionDto updated = toolDefinitionService.toggleEnabled(id, request.isEnabled());
            log.info("Tool enabled toggled: id={}, toolId={}, enabled={}", 
                    id, updated.getToolId(), updated.isEnabled());
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            log.warn("Failed to toggle tool enabled: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of(
                    "error", e.getMessage(),
                    "code", "TOOL_TOGGLE_FAILED"
            ));
        }
    }
}
