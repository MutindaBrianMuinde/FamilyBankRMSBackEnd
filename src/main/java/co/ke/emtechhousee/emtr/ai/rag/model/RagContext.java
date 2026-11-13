package co.ke.emtechhousee.emtr.ai.rag.model;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * Holds the result of the retrieval step in the RAG pipeline.
 *
 * <p>RAG stands for Retrieval-Augmented Generation. The pipeline has two phases:
 * <ol>
 *   <li><b>Retrieval</b> — search pgvector for chunks similar to the user's question.
 *       The result is captured in this class.</li>
 *   <li><b>Generation</b> — feed those chunks as context into Ollama and stream the answer.</li>
 * </ol>
 *
 * <p>If {@code grounded} is {@code false}, the retrieval found nothing similar enough
 * and generation should be skipped — we answer "I don't know" rather than hallucinate.
 */
@Data
@Builder
public class RagContext {

    /**
     * {@code true} if at least one chunk exceeded the similarity threshold.
     * {@code false} means no relevant content was found — do not call the LLM.
     */
    private boolean grounded;

    /**
     * The retrieved chunk texts joined together, ready to be inserted into the prompt.
     * Only meaningful when {@code grounded} is {@code true}.
     */
    private String contextText;

    /**
     * Metadata references for the chunks that were retrieved.
     * Sent to the client so the UI can show where the answer came from.
     */
    private List<ChunkSource> sources;

    /**
     * Convenience factory — returns an ungrounded context with empty sources.
     * Use this when the vector search returned no results above the threshold.
     *
     * @return an empty, ungrounded {@code RagContext}
     */
    public static RagContext empty() {
        return RagContext.builder()
                .grounded(false)
                .contextText("")
                .sources(List.of())
                .build();
    }
}
