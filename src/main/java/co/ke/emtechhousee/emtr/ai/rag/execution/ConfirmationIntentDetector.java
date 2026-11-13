package co.ke.emtechhousee.emtr.ai.rag.execution;

import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Detects the user's intent when a plan is awaiting confirmation (Phase 6).
 *
 * <p>When the conversation is in {@code PLAN_PROPOSED}, the next user turn is interpreted as one of:
 * <ul>
 *   <li>{@link Intent#CONFIRM} — proceed and execute the pending plan</li>
 *   <li>{@link Intent#REJECT} — cancel; discard the pending plan</li>
 *   <li>{@link Intent#AMEND} — the user wants changes / asked something else → re-plan</li>
 * </ul>
 *
 * <p>Rules-first: short affirmations/negations are matched deterministically (no LLM cost/latency).
 * Anything ambiguous falls back to a single cheap orchestrator-LLM classification. On any failure we
 * default to {@link Intent#AMEND} — the safe choice, because it never executes without a clear yes.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ConfirmationIntentDetector {

    public enum Intent { CONFIRM, REJECT, AMEND }

    private final ModelResolver modelResolver;

    private static final Set<String> CONFIRM_WORDS = Set.of(
            "yes", "y", "yeah", "yep", "yup", "sure", "ok", "okay", "proceed", "go", "go ahead",
            "confirm", "confirmed", "i confirm", "do it", "run it", "execute", "run", "continue",
            "approve", "approved", "please do", "please proceed", "lets go", "let's go", "yes please");

    private static final Set<String> REJECT_WORDS = Set.of(
            "no", "n", "nope", "nah", "cancel", "stop", "abort", "don't", "dont", "do not",
            "no thanks", "no thank you", "reject", "discard", "never mind", "nevermind", "forget it");

    /** Neutral connective words allowed to appear alongside a pure affirmation/negation. */
    private static final Set<String> FILLER_WORDS = Set.of(
            "please", "just", "and", "then", "now", "it", "that", "the", "plan", "thanks",
            "thank", "you", "lets", "let's", "ahead", "with", "this", "one",
            // "continue with the rest / proceed with the remaining ones" — resuming a capped batch.
            "rest", "remaining", "remainder", "others", "ones", "of", "them", "all");

    private static final String SYSTEM = """
            A plan was proposed to the user and they replied. Classify their reply as exactly one of:
            - confirm: they want to go ahead and run the proposed plan as-is
            - reject: they want to cancel / not run it
            - amend: they want changes, asked a different question, or added/removed items

            Respond with ONLY one lowercase word: confirm, reject, or amend.
            """;

    /**
     * Classify the follow-up reply against a pending plan.
     *
     * @param reply the user's latest message
     * @return the detected {@link Intent} (never null)
     */
    public Intent detect(String reply) {
        if (reply == null || reply.isBlank()) return Intent.AMEND;
        String norm = reply.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[.!,;:]+$", "")   // strip trailing punctuation
                .trim();

        // Rules-first: exact short affirmations/negations.
        if (CONFIRM_WORDS.contains(norm)) return Intent.CONFIRM;
        if (REJECT_WORDS.contains(norm)) return Intent.REJECT;

        // Short replies made up ONLY of affirmation/filler tokens (e.g. "yes please", "ok go ahead").
        // We deliberately do NOT confirm on a short imperative that merely starts with a confirm word
        // (e.g. "run kenya onboarding") — that is a NEW request and must re-plan, not execute the
        // stale plan. So we require every token to be an affirmation/filler word.
        String[] tokens = norm.split("\\s+");
        if (norm.length() <= 24) {
            if (allIn(tokens, CONFIRM_WORDS, FILLER_WORDS)) return Intent.CONFIRM;
            if (allIn(tokens, REJECT_WORDS, FILLER_WORDS)) return Intent.REJECT;
        }

        // Ambiguous / longer reply → single cheap LLM classification, default AMEND on any issue.
        try {
            Prompt prompt = new Prompt(List.of(
                    new SystemMessage(SYSTEM),
                    new UserMessage("User reply: \"" + reply.trim() + "\"")));
            String out = modelResolver.orchestratorChat().call(prompt)
                    .getResult().getOutput().getText();
            if (out != null) {
                String o = out.trim().toLowerCase(Locale.ROOT);
                if (o.contains("confirm")) return Intent.CONFIRM;
                if (o.contains("reject")) return Intent.REJECT;
            }
        } catch (Exception e) {
            log.warn("Confirmation intent LLM fallback failed ({}), defaulting to AMEND", e.getMessage());
        }
        return Intent.AMEND;
    }

    /** True if every token is contained in at least one of the provided sets, and at least one
     *  token is a primary (non-filler) match so a reply of pure filler doesn't match. */
    @SafeVarargs
    private static boolean allIn(String[] tokens, Set<String>... sets) {
        boolean anyPrimary = false;
        for (String t : tokens) {
            if (t.isBlank()) continue;
            boolean matched = false;
            boolean primary = false;
            for (int i = 0; i < sets.length; i++) {
                if (sets[i].contains(t)) {
                    matched = true;
                    if (i == 0) primary = true; // first set is the CONFIRM/REJECT set
                }
            }
            if (!matched) return false;
            if (primary) anyPrimary = true;
        }
        return anyPrimary;
    }
}
