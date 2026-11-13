package co.ke.emtechhousee.emtr.ai.knowledgebase.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

/**
 * Summary of what happened when one document was ingested.
 *
 * <p>Returned by {@link co.ke.emtechhousee.emtr.ai.knowledgebase.service.KbIngestionService}
 * for each file processed. The counts explain why an ingest was fast (many skipped)
 * or slow (many created/updated — Ollama had to embed each one).
 */
@Data
@Builder
@AllArgsConstructor
public class IngestResult {

    /** The document identifier that was processed, e.g. {@code "system-configurations/summary-configurations.user-guide"} */
    private String docId;

    /** Sections embedded for the first time (new additions to the knowledge base). */
    private int created;

    /** Sections whose content changed and were re-embedded. */
    private int updated;

    /** Sections whose hash matched — embedding was skipped entirely. */
    private int skipped;

    /**
     * Sections that were active in the registry but are no longer present in the file.
     * Their vectors are deleted from pgvector and the registry row is marked inactive.
     */
    private int deactivated;

    /**
     * Total sections evaluated (created + updated + skipped).
     * Deactivated rows are not counted here because they no longer exist in the current file.
     */
    public int total() {
        return created + updated + skipped;
    }
}
