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
 * <p>Later phases add more frame types on the same channel:
 * <ul>
 *   <li><b>PLAN</b> / <b>CLARIFY</b> (Phase 5) — a proposed plan to confirm, or a clarifying question.</li>
 *   <li><b>EXEC_START</b> / <b>STEP_START</b> / <b>STEP_RESULT</b> / <b>EXEC_DONE</b> (Phase 6) —
 *       live per-step execution progress after the user confirms a plan.</li>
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

    /**
     * The proposed tool plan — only present on PLAN frames (Phase 5). The client renders this as a
     * confirmation UI; nothing executes until the user explicitly confirms (Phase 6).
     */
    private co.ke.emtechhousee.emtr.ai.rag.planning.PlanningDtos.ToolPlan plan;

    /**
     * The tool candidates the planner considered — present on PLAN/CLARIFY frames for transparency.
     */
    private List<co.ke.emtechhousee.emtr.ai.rag.planning.PlanningDtos.PlanToolCandidate> candidates;

    // ── Phase 6 execution fields ────────────────────────────────────────────────
    /** 1-based index of the step this frame refers to — present on STEP_START/STEP_RESULT. */
    private Integer stepIndex;
    /** Total number of steps in the executing plan — present on EXEC_START/STEP_* frames. */
    private Integer stepCount;
    /** Plain-language label for the current step — present on STEP_START/STEP_RESULT. */
    private String stepLabel;
    /** Whether the step succeeded — present on STEP_RESULT. */
    private Boolean stepSuccess;
    /** Count of succeeded / failed steps in the final summary — present on EXEC_DONE. */
    private Integer succeededCount;
    private Integer failedCount;

    // ── VISUALIZE: LLM-generated dashboard spec ─────────────────────────────────
    /**
     * Present on VISUALIZE frames — the full {@code DashboardSpec} the Brain LLM produced for a
     * visualization request. The client renders a "Dashboard Ready" confirmation card and, on
     * confirm, opens the dashboard tab and resolves the spec's data bindings. A single structured
     * frame (no streaming), like PLAN.
     */
    private co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardSpecDtos.DashboardSpec dashboardSpec;

    // ── Phase 4: per-step confirmation ──────────────────────────────────────────
    /**
     * Present on STEP_CONFIRM frames — the pending step whose inferred/missing inputs need the
     * user's confirmation before it runs. The client renders proposed inputs with a Proceed/Cancel
     * (and optional edit) affordance; on "proceed" the run resumes from this node.
     */
    private co.ke.emtechhousee.emtr.ai.rag.execution.ToolExecutionEngine.PendingConfirmation pendingConfirmation;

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

    /**
     * Creates a PLAN frame (Phase 5) carrying a proposed, unconfirmed tool plan for the user to
     * review and approve. Nothing is executed — execution happens only after explicit confirmation.
     *
     * @param sessionId  the active chat session identifier
     * @param plan       the proposed plan (summary + steps)
     * @param candidates the tool candidates that were considered
     * @return a PLAN frame
     */
    public static AiResponseChunk plan(
            String sessionId,
            co.ke.emtechhousee.emtr.ai.rag.planning.PlanningDtos.ToolPlan plan,
            List<co.ke.emtechhousee.emtr.ai.rag.planning.PlanningDtos.PlanToolCandidate> candidates) {
        return AiResponseChunk.builder()
                .type("PLAN")
                .sessionId(sessionId)
                .plan(plan)
                .candidates(candidates)
                .build();
    }

    /**
     * Creates a CLARIFY frame (Phase 5) when the planner needs more information (missing_info) or
     * the action intent was not confident enough to plan. No plan is rendered and nothing executes.
     *
     * @param sessionId the active chat session identifier
     * @param question  the clarifying question to show the user
     * @return a CLARIFY frame
     */
    public static AiResponseChunk clarify(String sessionId, String question) {
        return clarify(sessionId, question, null);
    }

    /**
     * Creates a CLARIFY frame (Phase 5) carrying the clarifying question and, optionally, the tool
     * candidates that were considered — so the UI can still show "tools considered" transparency on
     * the clarify path (e.g. when the planner had candidates but needed more info).
     *
     * @param sessionId  the active chat session identifier
     * @param question   the clarifying question to show the user
     * @param candidates the tool candidates that were considered (may be null/empty)
     * @return a CLARIFY frame
     */
    public static AiResponseChunk clarify(
            String sessionId,
            String question,
            List<co.ke.emtechhousee.emtr.ai.rag.planning.PlanningDtos.PlanToolCandidate> candidates) {
        return AiResponseChunk.builder()
                .type("CLARIFY")
                .sessionId(sessionId)
                .message(question)
                .candidates(candidates)
                .build();
    }

    /**
     * Creates a VISUALIZE frame carrying the generated {@code DashboardSpec}. No streaming — the spec
     * is a single structured JSON object the client renders as a confirmable dashboard.
     *
     * @param sessionId the active chat session identifier
     * @param spec      the full dashboard spec produced by the Brain LLM
     * @return a VISUALIZE frame
     */
    public static AiResponseChunk visualize(
            String sessionId,
            co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardSpecDtos.DashboardSpec spec) {
        return AiResponseChunk.builder()
                .type("VISUALIZE")
                .sessionId(sessionId)
                .dashboardSpec(spec)
                .build();
    }

    // ── Phase 6 execution frames ────────────────────────────────────────────────

    /** Sent once when a confirmed plan begins executing. */
    public static AiResponseChunk execStart(String sessionId, int stepCount, String message) {
        return AiResponseChunk.builder()
                .type("EXEC_START")
                .sessionId(sessionId)
                .stepCount(stepCount)
                .message(message)
                .build();
    }

    /** Sent just before a step runs, so the UI can show it as in-progress. */
    public static AiResponseChunk stepStart(String sessionId, int stepIndex, int stepCount, String stepLabel) {
        return AiResponseChunk.builder()
                .type("STEP_START")
                .sessionId(sessionId)
                .stepIndex(stepIndex)
                .stepCount(stepCount)
                .stepLabel(stepLabel)
                .build();
    }

    /** Sent after a step finishes with its success/failure and a plain-language message. */
    public static AiResponseChunk stepResult(String sessionId, int stepIndex, int stepCount,
                                             String stepLabel, boolean success, String message) {
        return AiResponseChunk.builder()
                .type("STEP_RESULT")
                .sessionId(sessionId)
                .stepIndex(stepIndex)
                .stepCount(stepCount)
                .stepLabel(stepLabel)
                .stepSuccess(success)
                .message(message)
                .build();
    }

    /** Sent once when execution completes (continue-and-report): overall summary + counts. */
    public static AiResponseChunk execDone(String sessionId, int succeededCount, int failedCount, String message) {
        return AiResponseChunk.builder()
                .type("EXEC_DONE")
                .sessionId(sessionId)
                .succeededCount(succeededCount)
                .failedCount(failedCount)
                .message(message)
                .build();
    }

    /**
     * Sent when a composite run pauses mid-graph awaiting the user's confirmation of a step's
     * inferred/missing inputs (Phase 4). The client shows the proposed inputs and a Proceed/Cancel
     * control; replying "proceed" resumes the run from the pending node.
     */
    public static AiResponseChunk stepConfirm(
            String sessionId,
            co.ke.emtechhousee.emtr.ai.rag.execution.ToolExecutionEngine.PendingConfirmation pending) {
        return AiResponseChunk.builder()
                .type("STEP_CONFIRM")
                .sessionId(sessionId)
                .message(pending != null ? pending.getPrompt() : "Please confirm to continue.")
                .pendingConfirmation(pending)
                .build();
    }
}
