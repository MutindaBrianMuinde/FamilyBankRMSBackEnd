package co.ke.emtechhousee.emtr.ai.rag.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.util.Map;

/**
 * Identifies one knowledge-base chunk that contributed to an AI answer.
 *
 * <p>Sent to the client in the {@code SOURCES} WebSocket frame so the UI can show
 * "this answer was drawn from: Summary Configurations > Overview" beneath the response.
 * This lets users verify and navigate to the original documentation.
 */
@Data
@Builder
@AllArgsConstructor
public class ChunkSource {

    /** Document identifier, e.g. {@code "system-configurations/summary-configurations.user-guide"} */
    private String docId;

    /** H2 heading of the specific section, e.g. {@code "Overview"} */
    private String section;

    /** Human-readable module name, e.g. {@code "System Configurations"} */
    private String module;

    /** Human-readable feature name, e.g. {@code "Summary Configurations"} */
    private String feature;

    /**
     * Constructs a {@code ChunkSource} from the metadata map stored alongside a vector.
     * The metadata keys ({@code doc_id}, {@code section}, {@code module}, {@code feature})
     * are set during ingestion by {@link co.ke.emtechhousee.emtr.ai.knowledgebase.service.MarkdownChunker}.
     *
     * @param metadata the metadata map from a Spring AI {@code Document}
     * @return a populated {@code ChunkSource}
     */
    public static ChunkSource from(Map<String, Object> metadata) {
        return ChunkSource.builder()
                .docId((String) metadata.getOrDefault("doc_id", "unknown"))
                .section((String) metadata.getOrDefault("section", "unknown"))
                .module((String) metadata.getOrDefault("module", ""))
                .feature((String) metadata.getOrDefault("feature", ""))
                .build();
    }
}
