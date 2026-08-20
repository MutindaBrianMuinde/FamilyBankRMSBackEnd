package co.ke.emtechhousee.emtr.ai.rag.model;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * A single WebSocket frame sent from the server to the client during an AI chat turn.
 *
 * <p>The client receives a sequence of these messages on {@code /topic/ai.response.{sessionId}}.
 * The {@code type} field tells the client how to handle each frame:
 *
 * <ul>
 *   <li><b>SOURCES</b> — sent first, before any text. Contains the knowledge-base chunks
 *       that were retrieved. The UI can show "Based on: ..." while the answer is loading.</li>
 *   <li><b>CHUNK</b>  — one or more tokens of the model's answer. Append {@code content}
 *       to the chat bubble on every CHUNK frame to create the live-typing effect.</li>
 *   <li><b>DONE</b>   — the model has finished. The client can stop the loading indicator.</li>
 *   <li><b>NO_CONTEXT</b> — the vector search found nothing above the similarity threshold.
 *       The model was not called. Show a "couldn't find relevant information" message.</li>
 *   <li><b>ERROR</b>  — something went wrong server-side. Show the {@code message} field.</li>
 * </ul>
 *
 * <h3>Typical frame sequence</h3>
 * <pre>
 *   SOURCES  → { type:"SOURCES",  sources:[...] }
 *   CHUNK    → { type:"CHUNK",    content:"The " }
 *   CHUNK    → { type:"CHUNK",    content:"summary " }
 *   CHUNK    → { type:"CHUNK",    content:"configuration..." }
 *   DONE     → { type:"DONE" }
 * </pre>
 */
@Data
@Builder
public class AiResponseChunk {

    /** Frame type — one of: SOURCES, CHUNK, DONE, NO_CONTEXT, ERROR */
    private String type;

    /** Echoed back so the client can match this frame to the correct chat session. */
    private String sessionId;

    /** Token text — only present on CHUNK frames. Append to the chat bubble. */
    private String content;

    /** Retrieved source chunks — only present on SOURCES frames. */
    private List<ChunkSource> sources;

    /** Human-readable error detail — only present on ERROR frames. */
    private String message;

    // ──────────────────────────────────────────────────────────────────────────
    // Static factory methods — keeps handler code clean and readable
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Creates a SOURCES frame containing the knowledge-base sections used to answer the question.
     *
     * @param sessionId the active chat session identifier
     * @param sources   the retrieved chunk references
     * @return a SOURCES frame
     */
    public static AiResponseChunk sources(String sessionId, List<ChunkSource> sources) {
        return AiResponseChunk.builder()
                .type("SOURCES")
                .sessionId(sessionId)
                .sources(sources)
                .build();
    }

    /**
     * Creates a CHUNK frame carrying a piece of the model's streamed answer.
     *
     * @param sessionId the active chat session identifier
     * @param content   the token text fragment
     * @return a CHUNK frame
     */
    public static AiResponseChunk chunk(String sessionId, String content) {
        return AiResponseChunk.builder()
                .type("CHUNK")
                .sessionId(sessionId)
                .content(content)
                .build();
    }

    /**
     * Creates a DONE frame signalling that the model has finished generating.
     *
     * @param sessionId the active chat session identifier
     * @return a DONE frame
     */
    public static AiResponseChunk done(String sessionId) {
        return AiResponseChunk.builder()
                .type("DONE")
                .sessionId(sessionId)
                .build();
    }

    /**
     * Creates a NO_CONTEXT frame when no relevant knowledge-base content was found.
     * The LLM is not called — we never hallucinate an answer.
     *
     * @param sessionId the active chat session identifier
     * @return a NO_CONTEXT frame
     */
    public static AiResponseChunk noContext(String sessionId) {
        return AiResponseChunk.builder()
                .type("NO_CONTEXT")
                .sessionId(sessionId)
                .message("No relevant information found in the knowledge base for this question.")
                .build();
    }

    /**
     * Creates an ERROR frame for unexpected failures during retrieval or generation.
     *
     * @param sessionId the active chat session identifier
     * @param message   brief description of what went wrong
     * @return an ERROR frame
     */
    public static AiResponseChunk error(String sessionId, String message) {
        return AiResponseChunk.builder()
                .type("ERROR")
                .sessionId(sessionId)
                .message(message)
                .build();
    }
}
