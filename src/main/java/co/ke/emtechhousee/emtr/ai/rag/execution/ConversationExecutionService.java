package co.ke.emtechhousee.emtr.ai.rag.execution;

import co.ke.emtechhousee.emtr.ai.rag.execution.ConversationExecutionState.State;
import co.ke.emtechhousee.emtr.ai.rag.planning.PlanningDtos.ToolPlan;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Manages the per-conversation execution state machine and the pending (proposed) plan (Phase 6).
 *
 * <p>All reads/writes go through the DB (the state must survive across turns, which are independent
 * STOMP messages). Serialization of the pending plan uses the same Jackson mapper the rest of the AI
 * module uses, so the round-trip matches the {@code PlanningDtos.ToolPlan} shape exactly.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ConversationExecutionService {

    private final ConversationExecutionStateRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public State getState(String conversationId) {
        return repository.findByConversationId(conversationId)
                .map(ConversationExecutionState::getState)
                .orElse(State.IDLE);
    }

    @Transactional(readOnly = true)
    public Optional<ToolPlan> getPendingPlan(String conversationId) {
        return repository.findByConversationId(conversationId)
                .map(ConversationExecutionState::getPendingPlanJson)
                .filter(json -> json != null && !json.isBlank())
                .flatMap(this::deserialize);
    }

    /** Record a proposed plan and move to PLAN_PROPOSED. */
    @Transactional
    public void markPlanProposed(String conversationId, ToolPlan plan, String userRequest) {
        ConversationExecutionState s = load(conversationId);
        s.setState(State.PLAN_PROPOSED);
        s.setPendingPlanJson(serialize(plan));
        s.setPendingRequest(userRequest);
        repository.save(s);
        log.debug("Conversation {} → PLAN_PROPOSED", conversationId);
    }

    /** Move to EXECUTING (plan retained for the executor to read). */
    @Transactional
    public void markExecuting(String conversationId) {
        transition(conversationId, State.EXECUTING);
    }

    /** Clear the pending plan and return to IDLE (reject / amend / completion). */
    @Transactional
    public void reset(String conversationId) {
        ConversationExecutionState s = load(conversationId);
        s.setState(State.IDLE);
        s.setPendingPlanJson(null);
        s.setPendingRequest(null);
        s.setPendingStepJson(null);
        repository.save(s);
        log.debug("Conversation {} → IDLE (reset)", conversationId);
    }

    @Transactional
    public void markDone(String conversationId) {
        ConversationExecutionState s = load(conversationId);
        s.setState(State.DONE);
        s.setPendingPlanJson(null);
        s.setPendingRequest(null);
        s.setPendingStepJson(null);
        repository.save(s);
    }

    @Transactional
    public void markExecutionFailed(String conversationId) {
        ConversationExecutionState s = load(conversationId);
        s.setState(State.EXECUTION_FAILED);
        s.setPendingPlanJson(null);
        repository.save(s);
    }

    @Transactional
    public void markAwaitingInfo(String conversationId) {
        transition(conversationId, State.AWAITING_INFO);
    }

    /** Persist a paused composite run and move to AWAITING_STEP_CONFIRM (Phase 4). */
    @Transactional
    public void markAwaitingStepConfirm(String conversationId, PausedRunState paused) {
        ConversationExecutionState s = load(conversationId);
        s.setState(State.AWAITING_STEP_CONFIRM);
        s.setPendingStepJson(serializePaused(paused));
        repository.save(s);
        log.debug("Conversation {} → AWAITING_STEP_CONFIRM (node {})", conversationId,
                paused != null ? paused.getPendingNodeId() : null);
    }

    /** Read the paused composite run awaiting confirmation, if any. */
    @Transactional(readOnly = true)
    public Optional<PausedRunState> getPausedRun(String conversationId) {
        return repository.findByConversationId(conversationId)
                .map(ConversationExecutionState::getPendingStepJson)
                .filter(json -> json != null && !json.isBlank())
                .flatMap(this::deserializePaused);
    }

    // ── internals ──────────────────────────────────────────────────────────────

    private void transition(String conversationId, State target) {
        ConversationExecutionState s = load(conversationId);
        s.setState(target);
        repository.save(s);
        log.debug("Conversation {} → {}", conversationId, target);
    }

    private ConversationExecutionState load(String conversationId) {
        return repository.findByConversationId(conversationId)
                .orElseGet(() -> ConversationExecutionState.builder()
                        .conversationId(conversationId)
                        .state(State.IDLE)
                        .updatedAt(Instant.now())
                        .build());
    }

    private String serialize(ToolPlan plan) {
        try {
            return plan == null ? null : objectMapper.writeValueAsString(plan);
        } catch (Exception e) {
            log.warn("Failed to serialize pending plan: {}", e.getMessage());
            return null;
        }
    }

    private Optional<ToolPlan> deserialize(String json) {
        try {
            return Optional.of(objectMapper.readValue(json, ToolPlan.class));
        } catch (Exception e) {
            log.warn("Failed to deserialize pending plan: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private String serializePaused(PausedRunState paused) {
        try {
            return paused == null ? null : objectMapper.writeValueAsString(paused);
        } catch (Exception e) {
            log.warn("Failed to serialize paused run: {}", e.getMessage());
            return null;
        }
    }

    private Optional<PausedRunState> deserializePaused(String json) {
        try {
            return Optional.of(objectMapper.readValue(json, PausedRunState.class));
        } catch (Exception e) {
            log.warn("Failed to deserialize paused run: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
