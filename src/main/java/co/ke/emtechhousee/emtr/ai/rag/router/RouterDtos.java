package co.ke.emtechhousee.emtr.ai.rag.router;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/**
 * DTOs for the orchestrator router (Phase 2).
 *
 * <p>The router classifies incoming messages into categories before RAG processing:
 * <ul>
 *   <li>{@code FAQ} — user is asking how something works; route to RAG retrieval</li>
 *   <li>{@code ACTION} — user wants the assistant to perform a task; route to tool planning (Phase 5)</li>
 *   <li>{@code WEB_SEARCH} — question should be answered via web search, not internal KB</li>
 *   <li>{@code UNCLEAR} — cannot confidently classify; ask a clarifying question</li>
 * </ul>
 */
public final class RouterDtos {

    private RouterDtos() {}

    // ══════════════════════════════════════════════════════════════════════════
    // Enums
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Classification categories from the orchestrator router.
     */
    public enum RouterCategory {
        @JsonProperty("faq")
        FAQ,

        @JsonProperty("action")
        ACTION,

        @JsonProperty("web-search")
        WEB_SEARCH,

        @JsonProperty("visualize")
        VISUALIZE,

        @JsonProperty("unclear")
        UNCLEAR
    }

    /**
     * Confidence levels for router classification.
     */
    public enum RouterConfidence {
        @JsonProperty("high")
        HIGH,

        @JsonProperty("medium")
        MEDIUM,

        @JsonProperty("low")
        LOW
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Classification Result
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * The result of routing a user message.
     *
     * <p>Matches the JSON schema returned by the orchestrator LLM:
     * <pre>
     * {
     *   "category": "faq" | "action" | "web-search" | "unclear",
     *   "confidence": "high" | "medium" | "low",
     *   "reason": "one short phrase, for logging only"
     * }
     * </pre>
     */
    @Data
    @Builder
    public static class RouterClassification {
        private RouterCategory category;
        private RouterConfidence confidence;
        private String reason;

        /**
         * Data intents for a VISUALIZE classification — the request decomposed into concrete datasets
         * the dashboard needs. Produced in the SAME router call (no extra round trip) and handed to the
         * VISUALIZE stage, which uses them directly instead of re-decomposing. Empty/absent for every
         * other category.
         */
        private List<String> intents;

        /**
         * Create a fallback classification when the router fails.
         * Defaults to FAQ with low confidence to avoid blocking the user.
         */
        public static RouterClassification fallbackToFaq(String reason) {
            return RouterClassification.builder()
                    .category(RouterCategory.FAQ)
                    .confidence(RouterConfidence.LOW)
                    .reason(reason)
                    .build();
        }

        /**
         * Create an UNCLEAR classification for genuinely ambiguous input.
         */
        public static RouterClassification unclear(String reason) {
            return RouterClassification.builder()
                    .category(RouterCategory.UNCLEAR)
                    .confidence(RouterConfidence.HIGH)
                    .reason(reason)
                    .build();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Conversation Context
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * A single message in the conversation history for router context.
     */
    @Data
    @Builder
    public static class ConversationMessage {
        private String role;  // "user" or "assistant"
        private String content;
        private Instant timestamp;
    }

    /**
     * Context passed to the router for classification.
     */
    @Data
    @Builder
    public static class RouterContext {
        /** The current user message to classify. */
        private String currentMessage;

        /** Recent conversation history (oldest first). */
        private List<ConversationMessage> history;

        /** Session ID for logging/correlation. */
        private String sessionId;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Audit Log Entry
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Logged for each router classification (for debugging misroutes).
     */
    @Data
    @Builder
    public static class RouterAuditEntry {
        private String sessionId;
        private String userMessage;
        private RouterCategory category;
        private RouterConfidence confidence;
        private String reason;
        private long latencyMs;
        private Instant timestamp;
        private boolean wasFallback;
    }
}
