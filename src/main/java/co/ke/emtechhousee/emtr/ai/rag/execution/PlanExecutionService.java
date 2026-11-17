package co.ke.emtechhousee.emtr.ai.rag.execution;

import co.ke.emtechhousee.emtr.ai.rag.execution.ToolExecutionEngine.StepExecution;
import co.ke.emtechhousee.emtr.ai.rag.model.AiResponseChunk;
import co.ke.emtechhousee.emtr.ai.rag.planning.PlanningDtos.PlanStep;
import co.ke.emtechhousee.emtr.ai.rag.planning.PlanningDtos.ToolPlan;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Executes a confirmed plan step-by-step and streams live progress frames (Phase 6).
 *
 * <h3>Policy: continue-and-report per item</h3>
 * Every step is attempted even if an earlier one failed; each result is reported individually and a
 * final summary tallies successes/failures. This suits batch requests ("onboard currencies for
 * Kenya, Uganda, Tanzania, Ethiopia") where the user wants to know exactly which items went through.
 *
 * <h3>Safety</h3>
 * <ul>
 *   <li>A hard step cap prevents an over-long plan from executing unbounded.</li>
 *   <li>Execution acts strictly as the requesting user via the forwarded {@link AgentAuthContext};
 *       with no token, every step fails closed (401) rather than escalating.</li>
 *   <li>On a failed step, the technical doc chunk + error are used to produce a plain-language
 *       explanation (best-effort) instead of leaking raw errors.</li>
 * </ul>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PlanExecutionService {

    private final ToolExecutionEngine executionEngine;
    private final ToolFailureRecoveryService recoveryService;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;

    /** Matches CompositeToolTestRunner's cap — never auto-execute an unbounded plan. */
    private static final int HARD_STEP_CAP = 25;

    /**
     * Execute the plan, streaming EXEC_START → (STEP_START, STEP_RESULT)* → EXEC_DONE.
     *
     * @param destination the STOMP topic to publish frames to
     * @param sessionId   the per-request session id echoed on every frame
     * @param plan        the confirmed plan to execute
     * @param auth        the caller's forwardable auth context
     * @return a short natural-language summary of the outcome (for conversation history)
     */
    public ExecutionOutcome execute(String destination, String sessionId, ToolPlan plan, AgentAuthContext auth) {
        List<PlanStep> steps = plan != null ? plan.getSteps() : null;
        if (steps == null || steps.isEmpty()) {
            String msg = "There were no steps to run.";
            messagingTemplate.convertAndSend(destination, AiResponseChunk.execDone(sessionId, 0, 0, msg));
            return ExecutionOutcome.of(msg, 0, false);
        }

        int total = Math.min(steps.size(), HARD_STEP_CAP);
        boolean capped = steps.size() > HARD_STEP_CAP;

        log.info("╔══ [EXEC] Plan execution START — session={} steps={}{}",
                sessionId, total, capped ? " (capped from " + steps.size() + ")" : "");
        for (int i = 0; i < total; i++) {
            log.info("║   plan[{}] tool='{}' why='{}'", i + 1, steps.get(i).getTool(), steps.get(i).getWhy());
        }

        messagingTemplate.convertAndSend(destination, AiResponseChunk.execStart(
                sessionId, total,
                capped ? "Starting — I'll run the first " + total + " steps." : "Starting the requested actions."));

        // Fail closed if we can't act as the user. A refresh token alone is enough — the execution
        // engine can mint a fresh access token from it (see AgentTokenService).
        if (auth == null || (!auth.hasToken() && !auth.hasRefreshToken())) {
            String msg = "I couldn't verify your session, so I didn't run anything. Please reload and try again.";
            messagingTemplate.convertAndSend(destination, AiResponseChunk.execDone(sessionId, 0, total, msg));
            log.warn("Execution aborted: missing auth context for session {}", sessionId);
            return ExecutionOutcome.of(msg, 0, false);
        }

        int succeeded = 0;
        int failed = 0;

        for (int i = 0; i < total; i++) {
            PlanStep step = steps.get(i);
            int stepIndex = i + 1;
            String label = stepLabel(step);

            messagingTemplate.convertAndSend(destination,
                    AiResponseChunk.stepStart(sessionId, stepIndex, total, label));

            StepExecution result;
            try {
                result = executionEngine.execute(step.getTool(), step.getParameters(), auth);
            } catch (Exception e) {
                log.error("Unexpected error executing step {} ({}): {}", stepIndex, step.getTool(), e.getMessage(), e);
                result = StepExecution.builder()
                        .toolId(step.getTool()).success(false)
                        .message("Unexpected error: " + e.getMessage())
                        .build();
            }

            // ── Phase 4: the composite paused mid-graph for the user to confirm inferred/missing
            //    inputs. Stream a STEP_CONFIRM frame, snapshot the run (cursor + remaining plan
            //    steps + tallies), and stop — the outer handler persists it for resume on 'proceed'.
            if (result.isPaused() && result.getPending() != null) {
                var pending = result.getPending();
                log.info("║   ⏸ step {}/{} '{}' paused for confirmation (node {})",
                        stepIndex, total, step.getTool(), pending.getPendingNodeId());
                messagingTemplate.convertAndSend(destination, AiResponseChunk.stepConfirm(sessionId, pending));

                List<PlanStep> remaining = new java.util.ArrayList<>(steps.subList(i + 1, total));
                PausedRunState paused = PausedRunState.builder()
                        .compositeToolId(pending.getCompositeToolId())
                        .pendingNodeId(pending.getPendingNodeId())
                        .pendingNodeLabel(pending.getPendingNodeLabel())
                        .proposedInputs(pending.getProposedInputs())
                        .inferredParams(pending.getInferredParams())
                        .missingParams(pending.getMissingParams())
                        .accumulatedOutputs(pending.getAccumulatedOutputs())
                        .depth(pending.getDepth())
                        .prompt(pending.getPrompt())
                        .destination(destination)
                        .sessionId(sessionId)
                        .planStepIndex(i)
                        .planTotalSteps(total)
                        .remainingStepsJson(serializeSteps(remaining))
                        .succeededSoFar(succeeded)
                        .failedSoFar(failed)
                        .build();
                return ExecutionOutcome.paused(pending.getPrompt(), i, paused);
            }

            if (result.isSuccess()) {
                succeeded++;
                log.info("║   ✓ step {}/{} '{}' succeeded", stepIndex, total, step.getTool());
                messagingTemplate.convertAndSend(destination, AiResponseChunk.stepResult(
                        sessionId, stepIndex, total, label, true, "Done."));
            } else {
                failed++;
                log.warn("║   ✗ step {}/{} '{}' failed: httpStatus={} message={}",
                        stepIndex, total, step.getTool(), result.getHttpStatus(), result.getMessage());
                // Continue-and-report: explain the failure (doc-grounded) but keep going.
                String explanation = recoveryService.explainFailure(
                        result.getToolId(), result.getDocId(), result.getMessage(), result.getResponseBody());
                String message = explanation != null ? explanation
                        : (result.getMessage() != null ? result.getMessage() : "This step could not be completed.");
                messagingTemplate.convertAndSend(destination, AiResponseChunk.stepResult(
                        sessionId, stepIndex, total, label, false, message));
            }
        }

        String summary = buildSummary(succeeded, failed, total, capped);
        log.info("╚══ [EXEC] Plan execution DONE — session={} succeeded={} failed={}",
                sessionId, succeeded, failed);
        messagingTemplate.convertAndSend(destination,
                AiResponseChunk.execDone(sessionId, succeeded, failed, summary));
        return ExecutionOutcome.of(summary, total, capped);
    }

    /** Outcome of executing (a slice of) a plan. {@code ranCount} is how many steps were attempted
     *  this run; {@code capped} is true when the plan had more steps than the hard cap allowed;
     *  {@code paused} carries a resumable snapshot when the run stopped for user confirmation. */
    public record ExecutionOutcome(String summary, int ranCount, boolean capped, PausedRunState paused) {
        public static ExecutionOutcome of(String summary, int ranCount, boolean capped) {
            return new ExecutionOutcome(summary, ranCount, capped, null);
        }
        public static ExecutionOutcome paused(String summary, int ranCount, PausedRunState paused) {
            return new ExecutionOutcome(summary, ranCount, false, paused);
        }
        public boolean isPaused() { return paused != null; }
    }

    private String serializeSteps(List<PlanStep> steps) {
        try {
            return objectMapper.writeValueAsString(steps);
        } catch (Exception e) {
            log.warn("Failed to serialize remaining plan steps: {}", e.getMessage());
            return "[]";
        }
    }

    /**
     * Resume a previously-paused composite run at its pending node with the user-confirmed inputs,
     * then continue the remaining plan steps (which may pause again). Mirrors {@link #execute}'s
     * streaming + pause handling.
     */
    public ExecutionOutcome resume(PausedRunState paused, java.util.Map<String, Object> confirmedInputs,
                                   AgentAuthContext auth) {
        String destination = paused.getDestination();
        String sessionId = paused.getSessionId();
        int total = paused.getPlanTotalSteps();
        int succeeded = paused.getSucceededSoFar();
        int failed = paused.getFailedSoFar();

        if (auth == null || (!auth.hasToken() && !auth.hasRefreshToken())) {
            String msg = "I couldn't verify your session, so I didn't continue. Please reload and try again.";
            messagingTemplate.convertAndSend(destination, AiResponseChunk.execDone(sessionId, succeeded, failed, msg));
            return ExecutionOutcome.of(msg, 0, false);
        }

        int pausedStepIndex = paused.getPlanStepIndex();
        String label = paused.getPendingNodeLabel() != null ? paused.getPendingNodeLabel() : "step";
        messagingTemplate.convertAndSend(destination,
                AiResponseChunk.stepStart(sessionId, pausedStepIndex + 1, total, label));

        ToolExecutionEngine.ResumeCursor cursor = ToolExecutionEngine.ResumeCursor.builder()
                .compositeToolId(paused.getCompositeToolId())
                .pendingNodeId(paused.getPendingNodeId())
                .confirmedInputs(confirmedInputs != null ? confirmedInputs : paused.getProposedInputs())
                .accumulatedOutputs(paused.getAccumulatedOutputs())
                .depth(paused.getDepth())
                .build();

        StepExecution result;
        try {
            result = executionEngine.resumeComposite(paused.getCompositeToolId(), cursor, auth);
        } catch (Exception e) {
            log.error("Resume failed for composite {}: {}", paused.getCompositeToolId(), e.getMessage(), e);
            result = StepExecution.builder().toolId(paused.getCompositeToolId()).success(false)
                    .message("Unexpected error resuming: " + e.getMessage()).build();
        }

        // The resumed composite may pause AGAIN (a later node needs confirmation).
        if (result.isPaused() && result.getPending() != null) {
            var pending = result.getPending();
            messagingTemplate.convertAndSend(destination, AiResponseChunk.stepConfirm(sessionId, pending));
            PausedRunState next = pausedFrom(pending, destination, sessionId, pausedStepIndex, total,
                    paused.getRemainingStepsJson(), succeeded, failed);
            return ExecutionOutcome.paused(pending.getPrompt(), 0, next);
        }

        if (result.isSuccess()) {
            succeeded++;
            messagingTemplate.convertAndSend(destination, AiResponseChunk.stepResult(
                    sessionId, pausedStepIndex + 1, total, label, true, "Done."));
        } else {
            failed++;
            String explanation = recoveryService.explainFailure(
                    result.getToolId(), result.getDocId(), result.getMessage(), result.getResponseBody());
            String message = explanation != null ? explanation
                    : (result.getMessage() != null ? result.getMessage() : "This step could not be completed.");
            messagingTemplate.convertAndSend(destination, AiResponseChunk.stepResult(
                    sessionId, pausedStepIndex + 1, total, label, false, message));
        }

        // Continue the remaining plan steps after the resumed one.
        List<PlanStep> remaining = deserializeSteps(paused.getRemainingStepsJson());
        int baseIndex = pausedStepIndex + 1; // 0-based index of first remaining step
        for (int j = 0; j < remaining.size(); j++) {
            PlanStep step = remaining.get(j);
            int stepIndex = baseIndex + j + 1; // 1-based display
            String slabel = stepLabel(step);
            messagingTemplate.convertAndSend(destination, AiResponseChunk.stepStart(sessionId, stepIndex, total, slabel));

            StepExecution r;
            try {
                r = executionEngine.execute(step.getTool(), step.getParameters(), auth);
            } catch (Exception e) {
                r = StepExecution.builder().toolId(step.getTool()).success(false)
                        .message("Unexpected error: " + e.getMessage()).build();
            }

            if (r.isPaused() && r.getPending() != null) {
                var pending = r.getPending();
                messagingTemplate.convertAndSend(destination, AiResponseChunk.stepConfirm(sessionId, pending));
                List<PlanStep> stillRemaining = new java.util.ArrayList<>(remaining.subList(j + 1, remaining.size()));
                PausedRunState next = pausedFrom(pending, destination, sessionId, baseIndex + j, total,
                        serializeSteps(stillRemaining), succeeded, failed);
                return ExecutionOutcome.paused(pending.getPrompt(), j, next);
            }

            if (r.isSuccess()) {
                succeeded++;
                messagingTemplate.convertAndSend(destination, AiResponseChunk.stepResult(
                        sessionId, stepIndex, total, slabel, true, "Done."));
            } else {
                failed++;
                String explanation = recoveryService.explainFailure(
                        r.getToolId(), r.getDocId(), r.getMessage(), r.getResponseBody());
                String message = explanation != null ? explanation
                        : (r.getMessage() != null ? r.getMessage() : "This step could not be completed.");
                messagingTemplate.convertAndSend(destination, AiResponseChunk.stepResult(
                        sessionId, stepIndex, total, slabel, false, message));
            }
        }

        String summary = buildSummary(succeeded, failed, total, false);
        messagingTemplate.convertAndSend(destination, AiResponseChunk.execDone(sessionId, succeeded, failed, summary));
        return ExecutionOutcome.of(summary, total, false);
    }

    /** Build a PausedRunState from a fresh PendingConfirmation + plan context. */
    private PausedRunState pausedFrom(ToolExecutionEngine.PendingConfirmation pending, String destination,
                                      String sessionId, int planStepIndex, int total, String remainingJson,
                                      int succeeded, int failed) {
        return PausedRunState.builder()
                .compositeToolId(pending.getCompositeToolId())
                .pendingNodeId(pending.getPendingNodeId())
                .pendingNodeLabel(pending.getPendingNodeLabel())
                .proposedInputs(pending.getProposedInputs())
                .inferredParams(pending.getInferredParams())
                .missingParams(pending.getMissingParams())
                .accumulatedOutputs(pending.getAccumulatedOutputs())
                .depth(pending.getDepth())
                .prompt(pending.getPrompt())
                .destination(destination)
                .sessionId(sessionId)
                .planStepIndex(planStepIndex)
                .planTotalSteps(total)
                .remainingStepsJson(remainingJson)
                .succeededSoFar(succeeded)
                .failedSoFar(failed)
                .build();
    }

    private List<PlanStep> deserializeSteps(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, PlanStep.class));
        } catch (Exception e) {
            log.warn("Failed to deserialize remaining plan steps: {}", e.getMessage());
            return List.of();
        }
    }

    private String stepLabel(PlanStep step) {
        if (step.getWhy() != null && !step.getWhy().isBlank()) return step.getWhy();
        return step.getTool() != null ? step.getTool().replace('_', ' ') : "Step";
    }

    private String buildSummary(int succeeded, int failed, int total, boolean capped) {
        StringBuilder sb = new StringBuilder();
        if (failed == 0) {
            sb.append("All ").append(succeeded).append(succeeded == 1 ? " step" : " steps").append(" completed successfully.");
        } else if (succeeded == 0) {
            sb.append("None of the ").append(total).append(" steps could be completed. See the details above.");
        } else {
            sb.append(succeeded).append(" of ").append(total).append(" steps completed; ")
              .append(failed).append(failed == 1 ? " step failed." : " steps failed.")
              .append(" See the details above.");
        }
        if (capped) {
            sb.append(" I only ran the first ").append(total)
              .append(" steps for safety — let me know if you'd like me to continue with the rest.");
        }
        return sb.toString();
    }
}
