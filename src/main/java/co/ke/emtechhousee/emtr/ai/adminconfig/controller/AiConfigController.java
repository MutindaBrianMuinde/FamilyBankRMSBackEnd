package co.ke.emtechhousee.emtr.ai.adminconfig.controller;

import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.AiConfigDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.ingestion.IngestionJob;
import co.ke.emtechhousee.emtr.ai.adminconfig.ingestion.IngestionJobService;
import co.ke.emtechhousee.emtr.ai.adminconfig.ingestion.IngestionPlanDtos.IngestionPlanResponse;
import co.ke.emtechhousee.emtr.ai.adminconfig.ingestion.IngestionPlanService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.AiConfigService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ChunkService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * REST API for the AI Configuration Layer admin UI (Section 10.10).
 *
 * <p>Base path {@code /api/v1/ai/admin/config}. Every route is gated by the
 * {@code MANAGE_AI_KB} config policy in {@code GeneralHttpFilters}.
 */
@RestController
@RequestMapping("/api/v1/ai/admin/config")
@RequiredArgsConstructor
@Slf4j
public class AiConfigController {

    private final AiConfigService service;
    private final IngestionJobService ingestion;
    private final IngestionPlanService planService;
    private final ChunkService chunkService;

    // ── Overview ───────────────────────────────────────────────────────────────
    @GetMapping("/overview")
    public ResponseEntity<ApiResponse<OverviewDto>> overview() {
        return ResponseEntity.ok(ResponseBuilder.success(service.getOverview(), "Overview loaded"));
    }

    // ── Runtime profile (Behaviour + chat model) ───────────────────────────────
    @GetMapping("/runtime-profile")
    public ResponseEntity<ApiResponse<RuntimeProfileDto>> getRuntime() {
        return ResponseEntity.ok(ResponseBuilder.success(service.getRuntimeProfile(), "Runtime profile loaded"));
    }

    @PutMapping("/runtime-profile")
    public ResponseEntity<ApiResponse<RuntimeProfileDto>> updateRuntime(@RequestBody RuntimeProfileDto dto) {
        return ResponseEntity.ok(ResponseBuilder.success(service.updateRuntimeProfile(dto), "Runtime profile saved"));
    }

    // ── Index profiles (ingest-time) ────────────────────────────────────────────
    @GetMapping("/index-profiles")
    public ResponseEntity<ApiResponse<List<IndexProfileDto>>> listProfiles() {
        return ResponseEntity.ok(ResponseBuilder.success(service.listIndexProfiles(), "Index profiles loaded"));
    }

    @PostMapping("/index-profiles")
    public ResponseEntity<ApiResponse<IndexProfileDto>> createProfile(@RequestBody CreateIndexProfileRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.createIndexProfile(req), "Draft index profile created"));
    }

    @PostMapping("/index-profiles/{id}/build")
    public ResponseEntity<ApiResponse<BuildProfileResponse>> buildProfile(@PathVariable UUID id) {
        return ResponseEntity.ok(ResponseBuilder.success(service.buildIndexProfile(id), "Rebuild started"));
    }

    @PostMapping("/index-profiles/{id}/promote")
    public ResponseEntity<ApiResponse<IndexProfileDto>> promoteProfile(@PathVariable UUID id) {
        return ResponseEntity.ok(ResponseBuilder.success(service.promoteIndexProfile(id), "Profile promoted"));
    }

    @DeleteMapping("/index-profiles/{id}")
    public ResponseEntity<ApiResponse<?>> retireProfile(@PathVariable UUID id) {
        service.retireIndexProfile(id);
        return ResponseEntity.ok(ResponseBuilder.success(null, "Profile retired"));
    }

    // ── Model registry (LLM / EMBEDDING / RERANKER) ─────────────────────────────
    @GetMapping("/models")
    public ResponseEntity<ApiResponse<List<ModelConfigDto>>> listModels() {
        return ResponseEntity.ok(ResponseBuilder.success(service.listModels(), "Models loaded"));
    }

    @PostMapping("/models")
    public ResponseEntity<ApiResponse<ModelConfigDto>> createModel(@RequestBody ModelConfigRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.createModel(req), "Model added"));
    }

    @PutMapping("/models/{id}")
    public ResponseEntity<ApiResponse<ModelConfigDto>> updateModel(@PathVariable UUID id, @RequestBody ModelConfigRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.updateModel(id, req), "Model updated"));
    }

    @PostMapping("/models/{id}/default")
    public ResponseEntity<ApiResponse<ModelConfigDto>> setDefaultModel(@PathVariable UUID id) {
        return ResponseEntity.ok(ResponseBuilder.success(service.setDefaultModel(id), "Default set"));
    }

    @DeleteMapping("/models/{id}")
    public ResponseEntity<ApiResponse<?>> deleteModel(@PathVariable UUID id) {
        service.deleteModel(id);
        return ResponseEntity.ok(ResponseBuilder.success(null, "Model deleted"));
    }

    // ── Documents ────────────────────────────────────────────────────────────
    @GetMapping("/documents")
    public ResponseEntity<ApiResponse<List<DocumentDto>>> documents() {
        return ResponseEntity.ok(ResponseBuilder.success(service.listDocuments(), "Documents loaded"));
    }

    // ── PLAN/CONFIRM/EMBED/COMMIT ingestion flow ───────────────────────────────

    /**
     * PLAN phase: Analyzes files, computes hashes, compares with DB.
     * Returns a detailed plan showing what needs to be embedded vs skipped.
     * No embedding happens here - just analysis.
     */
    @PostMapping(value = "/documents/plan", consumes = "multipart/form-data")
    public ResponseEntity<?> planIngestion(
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "docTypes", required = false) List<String> docTypes) {
        if (files == null || files.isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ResponseBuilder.failure("No files provided", HttpStatus.BAD_REQUEST));
        }
        IngestionPlanResponse plan = planService.createPlan(files, docTypes, currentUser());
        return ResponseEntity.ok(ResponseBuilder.success(plan, "Ingestion plan created"));
    }

    /**
     * CONFIRM phase: Executes the plan - embeds new/changed chunks, skips unchanged, removes deleted.
     * Returns an IngestionJob for live progress tracking via WebSocket.
     */
    @PostMapping("/documents/confirm/{planId}")
    public ResponseEntity<?> confirmIngestion(@PathVariable String planId) {
        var storedPlan = planService.getPlan(planId);
        if (storedPlan.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ResponseBuilder.failure("Plan not found or expired. Please re-upload files.", HttpStatus.NOT_FOUND));
        }
        IngestionJob job = ingestion.executeFromPlan(storedPlan.get(), currentUser());
        planService.removePlan(planId);  // Plan consumed
        return ResponseEntity.ok(ResponseBuilder.success(job, "Ingestion started"));
    }

    // ── Legacy direct upload (kept for backward compatibility) ─────────────────
    @PostMapping(value = "/documents/upload", consumes = "multipart/form-data")
    public ResponseEntity<?> upload(
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "docTypes", required = false) List<String> docTypes) {
        if (files == null || files.isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ResponseBuilder.failure("No files provided", HttpStatus.BAD_REQUEST));
        }
        // All UI uploads go to Client KB (source=CLIENT). Product KB comes from classpath ingestion.
        // `docTypes` carries the per-row document classification (user_guide | technical) for retrieval filtering.
        IngestionJob job = ingestion.startUpload(files, docTypes, currentUser());
        return ResponseEntity.ok(ResponseBuilder.success(job, "Ingestion started for " + files.size() + " file(s)"));
    }


    public ResponseEntity<?> ingestionStatus(@PathVariable String jobId) {
        IngestionJob job = ingestion.getJob(jobId);
        if (job == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ResponseBuilder.failure("Ingestion job not found: " + jobId, HttpStatus.NOT_FOUND));
        }
        return ResponseEntity.ok(ResponseBuilder.success(job, "Ingestion status"));
    }

    private String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "system";
    }

    // ── Chunk operations (view, edit, delete) ─────────────────────────────────

    /**
     * Get all chunks for a document by docId.
     * Used by the chunk viewer expansion in the documents table.
     * Uses query param instead of path variable since docId contains slashes (e.g., "client/doc-name").
     */
    @GetMapping("/documents/chunks")
    public ResponseEntity<?> getDocumentChunks(@RequestParam("docId") String docId) {
        return ResponseEntity.ok(ResponseBuilder.success(
                chunkService.getChunksByDocId(docId), "Chunks loaded"));
    }

    /**
     * Get detailed chunk info including content.
     * Used by the chunk detail modal.
     */
    @GetMapping("/chunks/{chunkId}")
    public ResponseEntity<?> getChunkById(@PathVariable java.util.UUID chunkId) {
        return ResponseEntity.ok(ResponseBuilder.success(
                chunkService.getChunkById(chunkId), "Chunk detail loaded"));
    }

    /**
     * Update a chunk's content and re-embed.
     * Triggers a new embedding for the updated content.
     */
    @PutMapping("/chunks/{chunkId}")
    public ResponseEntity<?> updateChunk(
            @PathVariable java.util.UUID chunkId,
            @RequestBody co.ke.emtechhousee.emtr.ai.adminconfig.dto.ChunkDtos.ChunkUpdateRequest request) {
        return ResponseEntity.ok(ResponseBuilder.success(
                chunkService.updateChunk(chunkId, request), "Chunk updated and re-embedded"));
    }

    /**
     * Delete a single chunk and its vector.
     */
    @DeleteMapping("/chunks/{chunkId}")
    public ResponseEntity<?> deleteChunk(@PathVariable java.util.UUID chunkId) {
        return ResponseEntity.ok(ResponseBuilder.success(
                chunkService.deleteChunk(chunkId), "Chunk deleted"));
    }

    /**
     * Delete a document and all its chunks.
     * Uses query param instead of path variable since docId contains slashes.
     */
    @DeleteMapping("/documents/by-doc-id")
    public ResponseEntity<?> deleteDocument(@RequestParam("docId") String docId) {
        return ResponseEntity.ok(ResponseBuilder.success(
                chunkService.deleteDocument(docId), "Document deleted"));
    }

    // ── Audit log ────────────────────────────────────────────────────────────
    @GetMapping("/audit-log")
    public ResponseEntity<ApiResponse<List<AuditDto>>> audit() {
        return ResponseEntity.ok(ResponseBuilder.success(service.listAudit(), "Audit log loaded"));
    }

    // ── Test connection ──────────────────────────────────────────────────────
    @PostMapping("/test-connection")
    public ResponseEntity<ApiResponse<TestConnectionResult>> testConnection(@RequestBody TestConnectionRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.testConnection(req), "Connection tested"));
    }

    // ── Chunk preview ────────────────────────────────────────────────────────
    @PostMapping("/chunk-preview")
    public ResponseEntity<ApiResponse<ChunkPreviewResult>> chunkPreview(@RequestBody ChunkPreviewRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.previewChunks(req), "Preview generated"));
    }

    // ── Local error handling → clean ApiResponse envelopes ─────────────────────
    @ExceptionHandler({IllegalStateException.class, IllegalArgumentException.class})
    public ResponseEntity<ApiResponse<?>> handleBadState(RuntimeException e) {
        log.warn("AI config request rejected: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ResponseBuilder.failure(e.getMessage(), HttpStatus.BAD_REQUEST));
    }

    @ExceptionHandler(java.util.NoSuchElementException.class)
    public ResponseEntity<ApiResponse<?>> handleNotFound(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ResponseBuilder.failure(e.getMessage(), HttpStatus.NOT_FOUND));
    }
}
