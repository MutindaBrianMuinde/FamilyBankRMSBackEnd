package co.ke.emtechhousee.emtr.ai.knowledgebase.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Represents one chunk of a knowledge-base document — specifically one H2 section.
 *
 * <p>A Markdown file is split into multiple ChunkDocuments at each {@code ##} heading.
 * Two versions of the text are stored:
 * <ul>
 *   <li>{@code rawContent}  — the original heading + body, used to compute the SHA-256
 *       fingerprint for change detection.</li>
 *   <li>{@code embedContent} — rawContent prepended with a breadcrumb path
 *       (e.g. "System Configurations > Summary Configurations > Overview").
 *       This richer text is what gets sent to the embedding model so that similarity
 *       searches always have context about where a chunk came from.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChunkDocument {

    /**
     * Stable identifier for the source document, derived from its file path.
     * Example: {@code "system-configurations/summary-configurations.user-guide"}
     */
    private String docId;

    /**
     * The H2 heading text that starts this section.
     * Example: {@code "Overview"}
     */
    private String section;

    /**
     * The raw section content (heading + body text).
     * This is hashed with SHA-256 to detect whether the section changed since the last ingest.
     */
    private String rawContent;

    /**
     * The enriched content sent to the embedding model.
     * Format: {@code "<breadcrumb>\n\n<rawContent>"}
     */
    private String embedContent;

    /**
     * Key–value metadata stored alongside the vector in pgvector.
     * Typical keys: {@code module}, {@code feature}, {@code doc_type}, {@code section}, {@code doc_id}.
     * Used for metadata filtering during retrieval (e.g. return only user_guide chunks).
     */
    private Map<String, Object> metadata;
}
