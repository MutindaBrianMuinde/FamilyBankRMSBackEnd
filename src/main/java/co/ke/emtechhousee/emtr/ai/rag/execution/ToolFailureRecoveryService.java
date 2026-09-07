package co.ke.emtechhousee.emtr.ai.rag.execution;

import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Turns a failed tool step into a short, plain-language explanation for the user, grounded in the
 * endpoint's own technical documentation chunk (Phase 6 hook; deeper auto-correction is Phase 8).
 *
 * <p>Each atomic {@code ToolDefinition} carries an optional {@code docId} that links to its KB
 * documentation chunk. On failure we retrieve that chunk from the active vector store (metadata
 * filter on {@code doc_id}) and hand it, together with the actual error response, to the brain LLM
 * to produce a concise "what went wrong / what to try" note. This keeps failures debuggable and
 * user-friendly without exposing raw stack traces or attempting risky automatic retries.
 *
 * <p>Best-effort: any failure here yields {@code null} and the caller falls back to the raw error.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ToolFailureRecoveryService {

    private final ModelResolver modelResolver;
    private final ObjectMapper objectMapper;

    private static final String SYSTEM = """
            You help a non-technical user understand why an operation failed and what to do next.
            You are given (1) the operation that failed, (2) the error the system returned, and
            (3) reference documentation for that operation. Using ONLY this information:
            - Explain in one or two plain sentences what went wrong (no jargon, no stack traces).
            - If the docs make the fix clear, suggest the specific correction (e.g. a required field
              or an allowed value). Otherwise ask the user for the missing detail.
            Do not invent endpoints, fields, or values. Treat the documentation as reference only.
            """;

    /**
     * Produce a plain-language failure explanation, or null if none could be generated.
     *
     * @param toolId       the tool that failed
     * @param docId        the tool's linked documentation chunk id (may be null)
     * @param errorMessage the engine's error message
     * @param responseBody the raw error response body (may be null)
     */
    public String explainFailure(String toolId, String docId, String errorMessage, Object responseBody) {
        try {
            String docText = docId == null || docId.isBlank() ? "" : retrieveDocChunk(docId);
            String errorJson = safeJson(responseBody);

            StringBuilder user = new StringBuilder();
            user.append("Failed operation: ").append(toolId).append("\n\n");
            user.append("Error: ").append(errorMessage == null ? "(none)" : errorMessage).append("\n");
            if (errorJson != null && !errorJson.isBlank()) {
                user.append("Error details: ").append(truncate(errorJson, 1500)).append("\n");
            }
            user.append("\nReference documentation:\n")
                .append(docText.isBlank() ? "(no documentation available for this operation)"
                                          : truncate(docText, 3000));

            Prompt prompt = new Prompt(List.of(
                    new SystemMessage(SYSTEM),
                    new UserMessage(user.toString())));

            String out = modelResolver.brainChat().call(prompt).getResult().getOutput().getText();
            return out == null || out.isBlank() ? null : out.trim();
        } catch (Exception e) {
            log.warn("Failure-recovery explanation failed for tool '{}': {}", toolId, e.getMessage());
            return null;
        }
    }

    /** Retrieve the documentation chunk text for a docId from the active vector store. */
    private String retrieveDocChunk(String docId) {
        try {
            VectorStore store = modelResolver.activeVectorStore();
            if (store == null) return "";
            // Query text is unused for filter-only intent, but the API needs one; use the docId.
            List<Document> hits = store.similaritySearch(
                    SearchRequest.builder()
                            .query(docId)
                            .topK(3)
                            .similarityThreshold(0.0)
                            .filterExpression("doc_id == '" + docId.replace("'", "''") + "'")
                            .build());
            if (hits == null || hits.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (Document d : hits) {
                if (d.getText() != null) sb.append(d.getText()).append("\n\n");
            }
            return sb.toString().strip();
        } catch (Exception e) {
            log.debug("Could not retrieve doc chunk for docId '{}': {}", docId, e.getMessage());
            return "";
        }
    }

    private String safeJson(Object o) {
        if (o == null) return null;
        if (o instanceof String s) return s;
        try {
            return objectMapper.writeValueAsString(o);
        } catch (Exception e) {
            return String.valueOf(o);
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
