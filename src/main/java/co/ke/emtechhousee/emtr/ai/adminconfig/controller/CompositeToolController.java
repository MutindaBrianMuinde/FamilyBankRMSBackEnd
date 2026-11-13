package co.ke.emtechhousee.emtr.ai.adminconfig.controller;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.CompositeToolService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.CompositeToolTestRunner;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolRetrievalService;
import jakarta.servlet.http.HttpServletRequest;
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
 * REST controller for Composite (canvas-authored) Tool management and Test-Pipeline runs
 * (Phase 3/4). Mirrors the conventions of {@code ToolDefinitionController}.
 */
@RestController
@RequestMapping("/api/v1/ai/composite-tools")
@RequiredArgsConstructor
@Slf4j
public class CompositeToolController {

    private final CompositeToolService compositeToolService;
    private final CompositeToolTestRunner testRunner;
    private final ToolRetrievalService toolRetrievalService;

    // ══════════════════════════════════════════════════════════════════════════
    // CRUD
    // ══════════════════════════════════════════════════════════════════════════

    @PostMapping
    public ResponseEntity<?> create(@RequestBody CompositeToolRequest request, Authentication authentication) {
        try {
            String createdBy = authentication != null ? authentication.getName() : "system";
            CompositeToolDto created = compositeToolService.create(request, createdBy);
            log.info("Composite tool created: compositeToolId={}, by={}", created.getCompositeToolId(), createdBy);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage(), "code", "COMPOSITE_CREATE_FAILED"));
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(@PathVariable UUID id, @RequestBody CompositeToolRequest request) {
        try {
            CompositeToolDto updated = compositeToolService.update(id, request);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage(), "code", "COMPOSITE_UPDATE_FAILED"));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getById(@PathVariable UUID id) {
        return compositeToolService.getById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/by-composite-id/{compositeToolId}")
    public ResponseEntity<?> getByCompositeToolId(@PathVariable String compositeToolId) {
        return compositeToolService.getByCompositeToolId(compositeToolId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable UUID id) {
        try {
            compositeToolService.delete(id);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage(), "code", "COMPOSITE_DELETE_FAILED"));
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // List / toggle
    // ══════════════════════════════════════════════════════════════════════════

    @GetMapping
    public ResponseEntity<CompositeToolListResponse> listAll(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(compositeToolService.listAll(category, search));
    }

    @GetMapping("/categories")
    public ResponseEntity<List<String>> getCategories() {
        return ResponseEntity.ok(compositeToolService.listAll(null, null).getCategories());
    }

    @PatchMapping("/{id}/enabled")
    public ResponseEntity<?> toggleEnabled(@PathVariable UUID id, @RequestBody ToggleEnabledRequest request) {
        try {
            return ResponseEntity.ok(compositeToolService.toggleEnabled(id, request.isEnabled()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage(), "code", "COMPOSITE_TOGGLE_FAILED"));
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Test Pipeline
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Test-run a canvas graph with user-provided context and inputs for the first node.
     * Executes against real endpoints using the caller's own auth context (forwarded cookies +
     * identifying headers). No persistence required — the graph may be unsaved.
     *
     * <p>Pause/resume (Phase 4): if a step needs the user to confirm inferred/missing inputs, the
     * response comes back with {@code paused=true}, a {@code pendingConfirmation}, and a
     * {@code resumeState}. To continue, re-POST the SAME graph/inputs with {@code resumeState} set
     * (optionally editing {@code resumeState.confirmedInputs}); the run resumes at the pending node.
     */
    @PostMapping("/test-run")
    public ResponseEntity<TestRunResponse> testRun(@RequestBody TestRunRequest request, HttpServletRequest httpRequest) {
        TestRunResponse response = testRunner.run(request, httpRequest);
        return ResponseEntity.ok(response);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Retrieval index (Phase 4/5) — admin reindex + debug search preview
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Rebuild the tool retrieval embedding index from scratch (every enabled tool with a
     * description). Useful after bulk edits or after configuring/swapping the embedding model.
     */
    @PostMapping("/reindex")
    public ResponseEntity<?> reindex() {
        try {
            int indexed = toolRetrievalService.reindexAll();
            return ResponseEntity.ok(Map.of("indexed", indexed));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage(), "code", "TOOL_REINDEX_FAILED"));
        }
    }

    /**
     * Debug/preview the top_k tools the planner would retrieve for a given request. This is the
     * same recall step Phase 5 planning uses before handing candidates to the Brain LLM.
     */
    @GetMapping("/search-preview")
    public ResponseEntity<List<ToolRetrievalService.ToolCandidate>> searchPreview(
            @RequestParam("q") String query,
            @RequestParam(value = "topK", required = false, defaultValue = "5") int topK) {
        return ResponseEntity.ok(toolRetrievalService.retrieve(query, topK));
    }

    /** Health of the tool retrieval index (configured model, active table, row count, last error). */
    @GetMapping("/index-health")
    public ResponseEntity<ToolRetrievalService.IndexHealth> indexHealth() {
        return ResponseEntity.ok(toolRetrievalService.health());
    }
}
