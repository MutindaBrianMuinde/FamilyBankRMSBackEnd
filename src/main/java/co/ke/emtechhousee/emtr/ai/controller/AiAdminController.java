package co.ke.emtechhousee.emtr.ai.controller;

import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.model.IngestResult;
import co.ke.emtechhousee.emtr.ai.knowledgebase.model.KbStatusResponse;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository;
import co.ke.emtechhousee.emtr.ai.knowledgebase.service.KbIngestionService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * REST controller for knowledge-base administration.
 *
 * <h3>Endpoints</h3>
 * <ul>
 *   <li>{@code POST /api/v1/ai/admin/ingest} — triggers the ingestion pipeline.
 *       Reads all {@code .md} files under {@code classpath:knowledge-base/}, chunks them,
 *       and sends only new or changed sections to Ollama for embedding.</li>
 *   <li>{@code GET  /api/v1/ai/admin/kb-status} — returns registry statistics so you can
 *       verify what is embedded, spot stale vectors, and confirm ingest results.</li>
 * </ul>
 *
 * <h3>Security</h3>
 * Both endpoints are registered in {@code GeneralHttpFilters} under the
 * {@code MANAGE_AI_KB} config policy. Only users whose role includes that permission
 * can call them. See {@code GeneralHttpFilters} for the full route-to-policy mapping.
 *
 * <h3>Performance note</h3>
 * The ingest endpoint is synchronous — it waits for Ollama to finish embedding before
 * returning. On the first run (all chunks new) this can take several minutes depending
 * on hardware. Subsequent runs are fast because unchanged chunks are skipped.
 */
@RestController
@RequestMapping("/api/v1/ai/admin")
@RequiredArgsConstructor
@Slf4j
public class AiAdminController {

    private final KbIngestionService ingestionService;
    private final KbChunkRegistryRepository registry;
    private final AiProperties aiProperties;

    // ──────────────────────────────────────────────────────────────────────────
    // POST /api/v1/ai/admin/ingest
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Triggers the knowledge-base ingestion pipeline.
     *
     * <p>The pipeline scans all Markdown files, splits them by {@code ##} heading,
     * computes a SHA-256 fingerprint per section, and only calls Ollama to embed
     * sections that are new or have changed. This makes re-ingestion after a small
     * doc update very fast.
     *
     * @param force when {@code true}, re-embeds every chunk regardless of its hash.
     *              Use this after switching the embedding model (e.g. bge-m3 → another model),
     *              because vectors from different models cannot be compared.
     *              Defaults to {@code false}.
     * @return a list of {@link IngestResult} objects — one per Markdown file processed —
     *         showing how many chunks were created, updated, skipped, and deactivated.
     */
    @PostMapping("/ingest")
    public ResponseEntity<ApiResponse<List<IngestResult>>> triggerIngest(
            @RequestParam(defaultValue = "false") boolean force) {

        log.info("Ingest requested via HTTP — force={}", force);

        try {
            List<IngestResult> results = ingestionService.ingestAll(force);

            int totalCreated  = results.stream().mapToInt(IngestResult::getCreated).sum();
            int totalUpdated  = results.stream().mapToInt(IngestResult::getUpdated).sum();
            int totalSkipped  = results.stream().mapToInt(IngestResult::getSkipped).sum();

            String message = String.format(
                    "Ingest complete — %d file(s) | created=%d updated=%d skipped=%d",
                    results.size(), totalCreated, totalUpdated, totalSkipped);

            return ResponseEntity.ok(ResponseBuilder.success(results, message));

        } catch (Exception e) {
            log.error("Ingest failed: {}", e.getMessage(), e);
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ResponseBuilder.success(null, "Ingest failed: " + e.getMessage()));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // GET /api/v1/ai/admin/kb-status
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Returns the current state of the knowledge-base registry.
     *
     * <p>Use this to verify:
     * <ul>
     *   <li>How many chunks are actively embedded in pgvector.</li>
     *   <li>Whether any chunks were produced by a different embedding model
     *       ({@code staleChunks > 0} → run {@code POST /ingest?force=true}).</li>
     *   <li>A per-document breakdown of active chunks.</li>
     * </ul>
     *
     * @return a {@link KbStatusResponse} with total, active, inactive, and stale counts
     *         plus a per-document summary
     */
    @GetMapping("/kb-status")
    public ResponseEntity<ApiResponse<KbStatusResponse>> getKbStatus() {

        String currentModel = aiProperties.getEmbedding().getModel();

        // Count rows using derived JPA queries (no manual SQL needed)
        long total      = registry.count();
        long active     = registry.countByActiveTrue();
        long inactive   = registry.countByActiveFalse();
        long stale      = registry.countByActiveTrueAndEmbeddingModelNot(currentModel);

        // Build per-document summary from all active chunks, grouped by docId
        List<KbChunkRegistry> activeChunks = registry.findAll()
                .stream()
                .filter(KbChunkRegistry::isActive)
                .toList();

        Map<String, Long> perDoc = activeChunks.stream()
                .collect(Collectors.groupingBy(KbChunkRegistry::getDocId, Collectors.counting()));

        List<KbStatusResponse.DocSummary> docSummaries = perDoc.entrySet().stream()
                .map(e -> KbStatusResponse.DocSummary.builder()
                        .docId(e.getKey())
                        .activeChunks(e.getValue())
                        .build())
                .sorted(Comparator.comparing(KbStatusResponse.DocSummary::getDocId))
                .toList();

        KbStatusResponse status = KbStatusResponse.builder()
                .totalChunks(total)
                .activeChunks(active)
                .inactiveChunks(inactive)
                .staleChunks(stale)
                .documents(docSummaries)
                .build();

        String message = stale > 0
                ? String.format("WARNING: %d chunk(s) embedded with a different model. Run POST /ingest?force=true", stale)
                : "Knowledge base is up to date";

        return ResponseEntity.ok(ResponseBuilder.success(status, message));
    }
}
