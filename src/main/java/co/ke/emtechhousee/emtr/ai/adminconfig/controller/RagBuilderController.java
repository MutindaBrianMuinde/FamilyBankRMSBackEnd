package co.ke.emtechhousee.emtr.ai.adminconfig.controller;

import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ChunkPreviewDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.RagBuilderDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ChunkPreviewService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.RagBuilderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * REST API for the RAG Builder — named chunking strategies and composable RAG profiles
 * (Section 10.x).
 *
 * <p>Base path {@code /api/v1/ai/admin/config}, alongside {@link AiConfigController}. Gated by
 * the same {@code MANAGE_AI_KB} config policy.
 */
@RestController
@RequestMapping("/api/v1/ai/admin/config")
@RequiredArgsConstructor
@Slf4j
public class RagBuilderController {

    private final RagBuilderService service;
    private final ChunkPreviewService previewService;

    // ── Upload-based chunk preview ──────────────────────────────────────────────

    /**
     * Upload a document and preview how a chunking strategy would split it. Only lightweight
     * chunk metadata is returned; the full body of a chunk is fetched on demand via
     * {@link #getPreviewChunk(String, String)}. This keeps the browser lean for very large docs.
     */
    @PostMapping(value = "/chunk-preview/upload", consumes = "multipart/form-data")
    public ResponseEntity<ApiResponse<PreviewResult>> previewUpload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "strategy", required = false) String strategy,
            @RequestParam(value = "headingLevel", required = false) Integer headingLevel,
            @RequestParam(value = "fixedSize", required = false) Integer fixedSize,
            @RequestParam(value = "overlap", required = false) Integer overlap,
            @RequestParam(value = "delimiter", required = false) String delimiter,
            @RequestParam(value = "keepDelimiter", required = false) Boolean keepDelimiter,
            @RequestParam(value = "regex", required = false) String regex) {
        PreviewResult result = previewService.preview(
                file, strategy, headingLevel, fixedSize, overlap, delimiter, keepDelimiter, regex);
        return ResponseEntity.ok(ResponseBuilder.success(result, "Preview generated"));
    }

    /** Fetch the full content of a single previewed chunk (for the detail modal). */
    @GetMapping("/chunk-preview/{previewId}/chunks/{chunkId}")
    public ResponseEntity<ApiResponse<PreviewChunkDetail>> getPreviewChunk(
            @PathVariable String previewId, @PathVariable String chunkId) {
        return ResponseEntity.ok(ResponseBuilder.success(
                previewService.getChunk(previewId, chunkId), "Chunk loaded"));
    }

    /** Discard a stored preview (optional cleanup when the user leaves the screen). */
    @DeleteMapping("/chunk-preview/{previewId}")
    public ResponseEntity<ApiResponse<?>> discardPreview(@PathVariable String previewId) {
        previewService.discard(previewId);
        return ResponseEntity.ok(ResponseBuilder.success(null, "Preview discarded"));
    }

    // ── Chunking strategies ─────────────────────────────────────────────────────
    @GetMapping("/chunking-strategies")
    public ResponseEntity<ApiResponse<List<ChunkingStrategyDto>>> listStrategies() {
        return ResponseEntity.ok(ResponseBuilder.success(service.listChunkingStrategies(), "Chunking strategies loaded"));
    }

    @PostMapping("/chunking-strategies")
    public ResponseEntity<ApiResponse<ChunkingStrategyDto>> createStrategy(@RequestBody ChunkingStrategyRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.createChunkingStrategy(req), "Chunking strategy created"));
    }

    @PutMapping("/chunking-strategies/{id}")
    public ResponseEntity<ApiResponse<ChunkingStrategyDto>> updateStrategy(@PathVariable UUID id, @RequestBody ChunkingStrategyRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.updateChunkingStrategy(id, req), "Chunking strategy updated"));
    }

    @DeleteMapping("/chunking-strategies/{id}")
    public ResponseEntity<ApiResponse<?>> deleteStrategy(@PathVariable UUID id) {
        service.deleteChunkingStrategy(id);
        return ResponseEntity.ok(ResponseBuilder.success(null, "Chunking strategy deleted"));
    }

    // ── RAG profiles ────────────────────────────────────────────────────────────
    @GetMapping("/rag-profiles")
    public ResponseEntity<ApiResponse<List<RagProfileDto>>> listProfiles() {
        return ResponseEntity.ok(ResponseBuilder.success(service.listProfiles(), "RAG profiles loaded"));
    }

    @PostMapping("/rag-profiles")
    public ResponseEntity<ApiResponse<RagProfileDto>> createProfile(@RequestBody RagProfileRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.createProfile(req), "RAG profile created"));
    }

    @PutMapping("/rag-profiles/{id}")
    public ResponseEntity<ApiResponse<RagProfileDto>> updateProfile(@PathVariable UUID id, @RequestBody RagProfileRequest req) {
        return ResponseEntity.ok(ResponseBuilder.success(service.updateProfile(id, req), "RAG profile updated"));
    }

    @PostMapping("/rag-profiles/{id}/activate")
    public ResponseEntity<ApiResponse<RagProfileDto>> activateProfile(@PathVariable UUID id) {
        return ResponseEntity.ok(ResponseBuilder.success(service.activateProfile(id), "RAG profile activated"));
    }

    @DeleteMapping("/rag-profiles/{id}")
    public ResponseEntity<ApiResponse<?>> deleteProfile(@PathVariable UUID id) {
        service.deleteProfile(id);
        return ResponseEntity.ok(ResponseBuilder.success(null, "RAG profile deleted"));
    }

    // ── Local error handling → clean ApiResponse envelopes ─────────────────────
    @ExceptionHandler({IllegalStateException.class, IllegalArgumentException.class})
    public ResponseEntity<ApiResponse<?>> handleBadState(RuntimeException e) {
        log.warn("RAG builder request rejected: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ResponseBuilder.failure(e.getMessage(), HttpStatus.BAD_REQUEST));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ApiResponse<?>> handleNotFound(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ResponseBuilder.failure(e.getMessage(), HttpStatus.NOT_FOUND));
    }
}
