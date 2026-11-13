package co.ke.emtechhousee.emtr.ai.rag.router;

import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.rag.router.RouterDtos.ConversationMessage;
import co.ke.emtechhousee.emtr.ai.rag.router.RouterDtos.RouterCategory;
import co.ke.emtechhousee.emtr.ai.rag.router.RouterDtos.RouterClassification;
import co.ke.emtechhousee.emtr.ai.rag.router.RouterDtos.RouterConfidence;
import co.ke.emtechhousee.emtr.ai.rag.router.RouterDtos.RouterContext;
import co.ke.emtechhousee.emtr.ai.rag.router.RouterDtos.RouterAuditEntry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Orchestrator Router Service (Phase 2).
 *
 * <p>Classifies incoming user messages into one of four categories before RAG processing:
 * <ul>
 *   <li>{@code FAQ} — route to RAG retrieval</li>
 *   <li>{@code ACTION} — route to tool planning (Phase 5)</li>
 *   <li>{@code WEB_SEARCH} — route to direct Brain LLM</li>
 *   <li>{@code UNCLEAR} — respond with clarifying question</li>
 * </ul>
 *
 * <p>This service uses the orchestratorLlm configured in the RAG profile (a fast/cheap model
 * for classification) rather than the brainLlm (used for planning and answering).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class OrchestratorRouterService {

    private final ModelResolver modelResolver;

    // Jackson mapper configured for lenient parsing
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(DeserializationFeature.READ_ENUMS_USING_TO_STRING, true);

    // Pattern to extract JSON from LLM responses that may include extra text
    private static final Pattern JSON_PATTERN = Pattern.compile("\\{[^{}]*\"category\"[^{}]*}", Pattern.DOTALL);

    private static final int MAX_RETRIES = 2;

    /**
     * System prompt for the router — static and cacheable (Phase 9).
     */
    private static final String ROUTER_SYSTEM_PROMPT = """
            You are the routing layer for ReconMaster's assistant. Your only job is
            to classify the user's latest message into exactly one category, using
            the conversation so far for context.

            Categories:
            - faq: the user is asking how something works, what a setting does, or
              wants information about the platform. No action should be taken.
            - action: the user wants you to actually perform a configuration or
              onboarding step on their behalf (e.g. set up a GL, upload/process a
              file, run a reconciliation).
            - web-search: the user is asking for information that should be answered
              using web search rather than the internal RAG/tooling path.
            - visualize: the user wants to SEE data — a dashboard, chart, graph,
              report, trend, breakdown, or visual summary built from live platform
              data (e.g. "show me ATM exception trends this month", "build a
              settlement summary dashboard", "chart the match rate over time").
              Choose this over action when the intent is to view/analyse data
              visually rather than perform a configuration or onboarding step.
            - unclear: you cannot confidently tell which of the above applies, or
              the message is a fragment that depends on missing context.

            When (and ONLY when) you choose "visualize", also decompose the request
            into a short list of concrete DATA INTENTS in the same response — each a
            single, self-contained description of ONE dataset the dashboard needs
            (what data, which module, what filters/time window), phrased so it can
            retrieve the right data tool by similarity search. Prefer 1–4 intents; do
            not invent datasets the user didn't ask for. For every other category,
            return an empty "intents" list.

            Respond with only this JSON, no other text:
            {
              "category": "faq" | "action" | "web-search" | "visualize" | "unclear",
              "confidence": "high" | "medium" | "low",
              "reason": "<one short phrase, for logging only>",
              "intents": ["<data intent 1>", "<data intent 2>"]
            }
            """;

    /**
     * Corrective prompt appended on retry when the first response was malformed.
     */
    private static final String RETRY_CORRECTION = """
            
            Your previous response was not valid JSON. Please respond with ONLY the JSON object,
            no markdown formatting, no explanation. Example:
            {"category": "faq", "confidence": "high", "reason": "asking about configuration"}
            """;

    // ══════════════════════════════════════════════════════════════════════════
    // Main Classification Method
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Classify a user message into one of the router categories.
     *
     * @param context The router context containing the message and history
     * @return Classification result (never null — returns UNCLEAR fallback on failure)
     */
    public RouterClassification classify(RouterContext context) {
        long startMs = System.currentTimeMillis();
        String sessionId = context.getSessionId();

        log.info("╔══════════════════════════════════════════════════════════════════════");
        log.info("║  ORCHESTRATOR ROUTER — Classification Start");
        log.info("╠══════════════════════════════════════════════════════════════════════");
        log.info("║  Session    : {}", sessionId);
        log.info("║  Message    : \"{}\"", truncate(context.getCurrentMessage(), 120));
        log.info("║  History    : {} prior turn(s)", 
                context.getHistory() != null ? context.getHistory().size() : 0);
        if (context.getHistory() != null && !context.getHistory().isEmpty()) {
            log.info("║  ┌─ Conversation Context ─────────────────────────────────────────");
            for (int i = 0; i < context.getHistory().size(); i++) {
                ConversationMessage msg = context.getHistory().get(i);
                log.info("║  │ [{}] {}: \"{}\"", i + 1, msg.getRole().toUpperCase(), 
                        truncate(msg.getContent(), 80));
            }
            log.info("║  └────────────────────────────────────────────────────────────────");
        }

        // ── Step 1: Resolve Orchestrator LLM ──────────────────────────────────
        ChatModel orchestrator;
        try {
            log.info("║  [1] Resolving orchestrator LLM...");
            orchestrator = modelResolver.orchestratorChat();
            log.info("║      ✓ Orchestrator resolved successfully");
        } catch (Exception e) {
            log.warn("║      ✗ Orchestrator resolution FAILED: {}", e.getMessage());
            log.info("║  [FALLBACK] Returning UNCLEAR — orchestrator unavailable");
            log.info("╚══════════════════════════════════════════════════════════════════════");
            return logAndReturn(context, RouterClassification.unclear(
                    "orchestrator unavailable: " + e.getMessage()), startMs, true);
        }

        // ── Step 2: Build & Send Classification Prompt ────────────────────────
        RouterClassification result = null;
        Exception lastError = null;
        String lastRawResponse = null;

        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                // On retry, add corrective instruction
                Prompt prompt = buildPrompt(context, attempt > 1);
                
                log.info("║  [2.{}] Calling orchestrator LLM (attempt {}/{})", attempt, attempt, MAX_RETRIES);
                log.info("║      → Prompt: {} messages, {} chars total", 
                        prompt.getInstructions().size(),
                        prompt.getInstructions().stream()
                                .mapToInt(m -> m.getText().length()).sum());
                
                long callStart = System.currentTimeMillis();
                String response = orchestrator.call(prompt).getResult().getOutput().getText();
                long callMs = System.currentTimeMillis() - callStart;
                lastRawResponse = response;
                
                log.info("║      ← Response received in {}ms", callMs);
                log.info("║      Raw: \"{}\"", truncate(response, 150));
                
                // ── Step 3: Parse JSON Response ───────────────────────────────
                log.info("║  [3.{}] Parsing classification JSON...", attempt);
                result = parseClassification(response);
                
                if (result != null) {
                    log.info("║      ✓ Parsed successfully:");
                    log.info("║        category   = {}", result.getCategory());
                    log.info("║        confidence = {}", result.getConfidence());
                    log.info("║        reason     = \"{}\"", result.getReason());
                    if (result.getIntents() != null && !result.getIntents().isEmpty()) {
                        log.info("║        intents    = {}", result.getIntents());
                    }
                    break;
                }
                
                log.warn("║      ✗ Parse failed — schema incomplete or malformed");
                if (attempt < MAX_RETRIES) {
                    log.info("║      → Retrying with corrective prompt...");
                }
            } catch (Exception e) {
                lastError = e;
                log.warn("║      ✗ Call failed: {}", e.getMessage());
            }
        }

        // ── Step 4: Handle Fallback ───────────────────────────────────────────
        if (result == null) {
            String reason = lastError != null 
                    ? "classification failed: " + lastError.getMessage()
                    : "malformed JSON after " + MAX_RETRIES + " retries";
            log.warn("║  [FALLBACK] All attempts failed — defaulting to UNCLEAR");
            log.warn("║      Last raw response: \"{}\"", truncate(lastRawResponse, 100));
            log.info("╚══════════════════════════════════════════════════════════════════════");
            // Per verification feedback: fallback to UNCLEAR, not FAQ
            // This ensures ambiguous/failed classifications get clarification, not silent execution
            return logAndReturn(context, RouterClassification.unclear(reason), startMs, true);
        }

        // ── Step 5: Log Final Classification ──────────────────────────────────
        long totalMs = System.currentTimeMillis() - startMs;
        log.info("╠══════════════════════════════════════════════════════════════════════");
        log.info("║  CLASSIFICATION COMPLETE");
        log.info("║  ┌─────────────────────────────────────────────────────────────────");
        log.info("║  │ Category   : {} ", result.getCategory());
        log.info("║  │ Confidence : {}", result.getConfidence());
        log.info("║  │ Reason     : \"{}\"", result.getReason());
        log.info("║  │ Latency    : {}ms", totalMs);
        log.info("║  └─────────────────────────────────────────────────────────────────");
        log.info("║  → Next: {}", describeNextStep(result));
        log.info("╚══════════════════════════════════════════════════════════════════════");

        return logAndReturn(context, result, startMs, false);
    }

    /**
     * Describe what happens next based on the classification (for logging).
     */
    private String describeNextStep(RouterClassification result) {
        return switch (result.getCategory()) {
            case FAQ -> "RAG retrieval pipeline";
            case ACTION -> result.getConfidence() == RouterConfidence.HIGH 
                    ? "Tool planning path (Phase 5)" 
                    : "Clarifying question (low/medium confidence)";
            case WEB_SEARCH -> "Direct Brain LLM (no RAG)";
            case VISUALIZE -> "Dashboard generation (VISUALIZE spec)";
            case UNCLEAR -> "Clarifying question (no RAG, no tools)";
        };
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Prompt Building
    // ══════════════════════════════════════════════════════════════════════════

    private Prompt buildPrompt(RouterContext context, boolean withCorrection) {
        List<Message> messages = new ArrayList<>();

        // System message (static, cacheable) + optional correction
        String systemText = withCorrection 
                ? ROUTER_SYSTEM_PROMPT + RETRY_CORRECTION 
                : ROUTER_SYSTEM_PROMPT;
        messages.add(new SystemMessage(systemText));

        // Conversation history (if any)
        if (context.getHistory() != null) {
            for (ConversationMessage msg : context.getHistory()) {
                if ("user".equalsIgnoreCase(msg.getRole())) {
                    messages.add(new UserMessage(msg.getContent()));
                } else if ("assistant".equalsIgnoreCase(msg.getRole())) {
                    messages.add(new AssistantMessage(msg.getContent()));
                }
            }
        }

        // Current user message to classify
        messages.add(new UserMessage(context.getCurrentMessage()));

        return new Prompt(messages);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // JSON Parsing with Schema Validation
    // ══════════════════════════════════════════════════════════════════════════

    private RouterClassification parseClassification(String response) {
        if (response == null || response.isBlank()) {
            return null;
        }

        // Try direct parse first
        RouterClassification result = null;
        try {
            result = MAPPER.readValue(response.strip(), RouterClassification.class);
        } catch (JsonProcessingException ignored) {
            // Fall through to extraction
        }

        // If direct parse failed, try to extract JSON from response with extra text
        if (result == null) {
            Matcher matcher = JSON_PATTERN.matcher(response);
            if (matcher.find()) {
                String jsonPart = matcher.group();
                try {
                    result = MAPPER.readValue(jsonPart, RouterClassification.class);
                } catch (JsonProcessingException ignored) {
                    // Fall through to manual
                }
            }
        }

        // If JSON parsing failed, try manual extraction as last resort
        if (result == null) {
            result = parseManually(response);
        }

        // SCHEMA VALIDATION: Require both category AND confidence to be present
        // This ensures "valid JSON matching schema on every call" per Phase 2 acceptance criteria
        if (result != null && !isSchemaComplete(result)) {
            log.debug("Incomplete schema — category={}, confidence={}", 
                    result.getCategory(), result.getConfidence());
            return null;  // Trigger retry
        }

        return result;
    }

    /**
     * Validate that the classification has all required fields per the schema.
     * Per Phase 2 acceptance criteria: "valid JSON matching schema on every call"
     */
    private boolean isSchemaComplete(RouterClassification result) {
        return result.getCategory() != null && result.getConfidence() != null;
    }

    /**
     * Manual parsing for cases where the LLM returns slightly non-standard JSON.
     * Only extracts category and confidence — reason defaults to "manually parsed".
     */
    private RouterClassification parseManually(String response) {
        String lower = response.toLowerCase();

        RouterCategory category = null;
        RouterConfidence confidence = null;
        String reason = "manually parsed";

        // Extract category (strict quoted matching only)
        if (lower.contains("\"faq\"") || lower.contains("'faq'")) {
            category = RouterCategory.FAQ;
        } else if (lower.contains("\"action\"") || lower.contains("'action'")) {
            category = RouterCategory.ACTION;
        } else if (lower.contains("\"web-search\"") || lower.contains("'web-search'") ||
                   lower.contains("\"web_search\"") || lower.contains("\"websearch\"")) {
            category = RouterCategory.WEB_SEARCH;
        } else if (lower.contains("\"visualize\"") || lower.contains("'visualize'")) {
            category = RouterCategory.VISUALIZE;
        } else if (lower.contains("\"unclear\"") || lower.contains("'unclear'")) {
            category = RouterCategory.UNCLEAR;
        }

        // Extract confidence (required for schema completeness)
        if (lower.contains("\"high\"") || lower.contains("'high'")) {
            confidence = RouterConfidence.HIGH;
        } else if (lower.contains("\"medium\"") || lower.contains("'medium'")) {
            confidence = RouterConfidence.MEDIUM;
        } else if (lower.contains("\"low\"") || lower.contains("'low'")) {
            confidence = RouterConfidence.LOW;
        }

        // Return null if either required field is missing (triggers retry)
        if (category == null || confidence == null) {
            return null;
        }

        return RouterClassification.builder()
                .category(category)
                .confidence(confidence)
                .reason(reason)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Audit Logging
    // ══════════════════════════════════════════════════════════════════════════

    private RouterClassification logAndReturn(RouterContext context, 
                                              RouterClassification result,
                                              long startMs,
                                              boolean wasFallback) {
        long latencyMs = System.currentTimeMillis() - startMs;

        RouterAuditEntry audit = RouterAuditEntry.builder()
                .sessionId(context.getSessionId())
                .userMessage(truncate(context.getCurrentMessage(), 500))
                .category(result.getCategory())
                .confidence(result.getConfidence())
                .reason(result.getReason())
                .latencyMs(latencyMs)
                .timestamp(Instant.now())
                .wasFallback(wasFallback)
                .build();

        // Structured audit log for querying/debugging misroutes
        log.info("ROUTER_AUDIT | session={} | category={} | confidence={} | reason=\"{}\" | latency={}ms | fallback={}",
                audit.getSessionId(),
                audit.getCategory(),
                audit.getConfidence(),
                audit.getReason(),
                audit.getLatencyMs(),
                audit.isWasFallback());

        return result;
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "…";
    }
}
