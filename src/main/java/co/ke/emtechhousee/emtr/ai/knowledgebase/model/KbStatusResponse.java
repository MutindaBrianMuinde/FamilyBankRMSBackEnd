package co.ke.emtechhousee.emtr.ai.knowledgebase.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * Summary of the current state of the knowledge-base registry.
 * Returned by {@code GET /api/v1/ai/admin/kb-status}.
 *
 * <p>Use this endpoint to:
 * <ul>
 *   <li>Check how many chunks are active in the vector store.</li>
 *   <li>Spot stale chunks that were embedded with a different model
 *       (non-zero {@code staleChunks} means you should run a forced ingest).</li>
 *   <li>See a per-document breakdown of chunk counts.</li>
 * </ul>
 */
@Data
@Builder
@AllArgsConstructor
public class KbStatusResponse {

    /** Total rows in kb_chunk_registry (active + inactive). */
    private long totalChunks;

    /** Rows where {@code is_active = true} — these have live vectors in pgvector. */
    private long activeChunks;

    /** Rows where {@code is_active = false} — sections removed from source files. */
    private long inactiveChunks;

    /**
     * Active chunks whose {@code embedding_model} does not match the currently configured model.
     * A non-zero value means some vectors were produced by a different model.
     * Run {@code POST /ingest?force=true} to re-embed everything under the current model.
     */
    private long staleChunks;

    /** Breakdown of active chunk counts per source document. */
    private List<DocSummary> documents;

    /**
     * Per-document chunk count summary.
     */
    @Data
    @Builder
    @AllArgsConstructor
    public static class DocSummary {

        /** Document identifier, e.g. {@code "system-configurations/summary-configurations.user-guide"} */
        private String docId;

        /** Number of active (embedded) chunks for this document. */
        private long activeChunks;
    }
}
