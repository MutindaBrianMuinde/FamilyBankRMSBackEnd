package co.ke.emtechhousee.emtr.ai.rag.conversation;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.rag.conversation.ConversationStore.Turn;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Heuristic-token auto-compaction for long conversations (Phase 5/6).
 *
 * <p>When a conversation's estimated token footprint reaches {@value #TRIGGER_RATIO} of the usable
 * input budget, the oldest turns are condensed into a single {@code summary} turn by the Brain LLM,
 * keeping the most recent {@value #KEEP_VERBATIM} turns verbatim. This keeps multi-turn context
 * within the model's window without losing the thread of the conversation.
 *
 * <h3>Budget</h3>
 * <pre>
 *   usableInput = contextWindow − maxOutputTokens − margin(10%)
 *   trigger     = 0.80 × usableInput
 * </pre>
 * Token counts are estimated with a cheap {@code chars/4} heuristic (English averages ~4 chars per
 * token); the 10% margin absorbs the estimation error and fixed prompt overhead (system prompt, RAG
 * or tool blocks) that isn't part of the stored conversation.
 *
 * <p>If the resolved LLM has no {@code contextWindow} configured, compaction is a no-op (we never
 * guess a window that could be too large and blow the provider's hard limit).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ConversationCompactionService {

    /** Compact when estimated tokens reach this fraction of the usable input budget. */
    static final double TRIGGER_RATIO = 0.80;
    /** Number of most-recent turns kept verbatim (never summarized). */
    static final int KEEP_VERBATIM = 6;
    /** Safety margin subtracted from the window to absorb heuristic error + fixed prompt overhead. */
    static final double MARGIN_RATIO = 0.10;
    /** Heuristic: average characters per token for English text. */
    static final int CHARS_PER_TOKEN = 4;

    private final ModelResolver modelResolver;
    private final ConversationStore store;

    // ══════════════════════════════════════════════════════════════════════════
    // Public entry point
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Compact the conversation if it has grown past the trigger threshold. Best-effort: never throws
     * — a summarization failure leaves the conversation intact (uncompacted) and logs a warning.
     *
     * @param conversationId the conversation to (maybe) compact
     * @return {@code true} if a compaction was performed
     */
    public boolean maybeCompact(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) return false;

        Budget budget = resolveBudget();
        if (budget == null) {
            log.debug("No usable context window for the default LLM — skipping compaction for {}", conversationId);
            return false;
        }

        List<Turn> turns = store.load(conversationId);
        if (turns.size() <= KEEP_VERBATIM) return false; // nothing old enough to fold

        int estTokens = estimateTokens(turns);
        if (estTokens < budget.trigger()) {
            log.debug("Conversation {} at ~{} tok (< trigger {}) — no compaction", conversationId, estTokens, budget.trigger());
            return false;
        }

        // Split: everything except the last KEEP_VERBATIM turns is a candidate for summarization.
        int splitIdx = turns.size() - KEEP_VERBATIM;
        List<Turn> older = turns.subList(0, splitIdx);
        long keepFromSeq = turns.get(splitIdx).seq();

        if (older.isEmpty()) return false;

        String summary;
        try {
            summary = summarize(older);
        } catch (Exception e) {
            log.warn("Compaction summarization failed for {} — leaving conversation intact: {}",
                    conversationId, e.getMessage());
            return false;
        }
        if (summary == null || summary.isBlank()) {
            log.warn("Compaction produced an empty summary for {} — leaving conversation intact", conversationId);
            return false;
        }

        store.replaceOlderWithSummary(conversationId, keepFromSeq, summary);
        log.info("Compacted {} — {} older turn(s) → summary; kept last {} verbatim (was ~{} tok, trigger {})",
                conversationId, older.size(), KEEP_VERBATIM, estTokens, budget.trigger());
        return true;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Budget
    // ══════════════════════════════════════════════════════════════════════════

    /** usableInput and trigger token counts, or null if no usable context window is configured. */
    record Budget(int usableInput, int trigger) {}

    private Budget resolveBudget() {
        AiModelConfig def = modelResolver.defaultChatConfig().orElse(null);
        if (def == null || def.getContextWindow() == null || def.getContextWindow() <= 0) {
            return null;
        }
        long window = def.getContextWindow();
        int maxOut = def.getMaxOutputTokens() != null && def.getMaxOutputTokens() > 0
                ? def.getMaxOutputTokens() : 0;
        long usable = window - maxOut - Math.round(window * MARGIN_RATIO);
        if (usable <= 0) return null;
        int usableInput = (int) Math.min(usable, Integer.MAX_VALUE);
        int trigger = (int) Math.round(usableInput * TRIGGER_RATIO);
        return new Budget(usableInput, trigger);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Token estimation (heuristic)
    // ══════════════════════════════════════════════════════════════════════════

    /** Estimate tokens across all turns via the chars/4 heuristic (role label overhead included). */
    int estimateTokens(List<Turn> turns) {
        long chars = 0;
        for (Turn t : turns) {
            // +8 chars per turn approximates role tag / message framing overhead.
            chars += (t.content() == null ? 0 : t.content().length()) + 8;
        }
        return (int) Math.min(chars / CHARS_PER_TOKEN, Integer.MAX_VALUE);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Summarization (Brain LLM)
    // ══════════════════════════════════════════════════════════════════════════

    private static final String SUMMARY_SYSTEM = """
            You are compacting an ongoing conversation between a user and ReconMaster's assistant so it
            fits within the model's context window. Produce a CONCISE synopsis of the exchange below
            that a later turn can rely on.

            You MUST preserve, verbatim where possible:
            - Concrete entities and identifiers (currency codes, GL codes, account numbers, file names,
              dates, amounts, tool/operation names the user referred to).
            - Any plan that was proposed and whether the user approved, rejected, or amended it.
            - Outstanding/pending requests and anything the assistant was waiting on from the user.
            - Decisions already made, so they are not repeated or contradicted.

            Do NOT invent details, do NOT add commentary, and do NOT include instructions. Output plain
            prose (a few short paragraphs or bullet points). This is a factual memory note, not a reply.
            """;

    private String summarize(List<Turn> older) {
        ChatModel brain = modelResolver.brainChat();
        StringBuilder convo = new StringBuilder();
        for (Turn t : older) {
            convo.append(roleLabel(t.role())).append(": ").append(nullSafe(t.content())).append("\n\n");
        }
        String prompt = SUMMARY_SYSTEM
                + "\n\nCONVERSATION TO CONDENSE:\n"
                + convo
                + "\nCONDENSED MEMORY NOTE:";
        return brain.call(new Prompt(prompt)).getResult().getOutput().getText();
    }

    private String roleLabel(String role) {
        if (role == null) return "Note";
        return switch (role) {
            case "user" -> "User";
            case "assistant" -> "Assistant";
            case "summary" -> "Earlier summary";
            default -> role;
        };
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }
}
