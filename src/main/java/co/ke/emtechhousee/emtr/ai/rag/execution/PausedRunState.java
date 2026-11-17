package co.ke.emtechhousee.emtr.ai.rag.execution;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Serializable snapshot of a composite tool run that paused awaiting the user's confirmation
 * (Phase 4). Persisted (as JSON) on {@link ConversationExecutionState} so the next turn's
 * "proceed" can resume the composite at exactly the pending node without re-running completed,
 * side-effecting steps.
 *
 * <p>It captures BOTH the engine-level resume cursor (composite id, pending node, accumulated
 * outputs, depth, proposed inputs) AND the surrounding plan context (the remaining plan steps and
 * the streaming session/destination) so a paused step inside a multi-step plan can continue the
 * rest of the plan after the paused composite completes.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PausedRunState {

    // ── Engine resume cursor ─────────────────────────────────────────────────
    /** Composite tool id whose graph is paused. */
    private String compositeToolId;
    /** Node id to resume at (the step we paused before). */
    private String pendingNodeId;
    /** Human label of the pending node (for the confirm UI / logging). */
    private String pendingNodeLabel;
    /** Inputs proposed for the pending node (deterministic + inferred), user-editable on confirm. */
    private Map<String, Object> proposedInputs;
    /** Param names whose values were inferred by a resolver (surface for confirmation). */
    private List<String> inferredParams;
    /** Required param names still missing (surface to ask the user). */
    private List<String> missingParams;
    /** Accumulated prior-step outputs (ref -> data) to seed the resumed run. */
    private Map<String, Object> accumulatedOutputs;
    /** Nesting depth at which the pause occurred. */
    private int depth;
    /** A short, user-facing description of what will run next. */
    private String prompt;

    // ── Surrounding plan context (so the outer plan can continue after resume) ──
    /** The STOMP destination to stream resumed frames to. */
    private String destination;
    /** The session id echoed on streamed frames. */
    private String sessionId;
    /** Index (0-based) of the plan step that is the paused composite. */
    private int planStepIndex;
    /** Total plan steps (for progress framing on resume). */
    private int planTotalSteps;
    /** Remaining plan steps AFTER the paused composite, as JSON (PlanningDtos.PlanStep list). */
    private String remainingStepsJson;
    /** Running success/failure tallies from steps already completed this plan run. */
    private int succeededSoFar;
    private int failedSoFar;
}
