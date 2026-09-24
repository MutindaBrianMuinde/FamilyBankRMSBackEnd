package co.ke.emtechhousee.emtr.ai.rag.execution;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Persisted execution state for a conversation (Phase 6).
 *
 * <p>There was no explicit conversation state machine before Phase 6 — each turn was classified and
 * planned independently. To safely support "propose a plan → wait → user confirms → execute", we
 * persist, per {@code conversationId}, the current {@link State} and (when a plan is awaiting
 * confirmation) the proposed plan as JSON. When the next turn arrives while in
 * {@link State#PLAN_PROPOSED}, a "yes/proceed/confirm" resolves against <i>this</i> stored plan
 * rather than re-planning from scratch.
 *
 * <pre>
 *   IDLE ──(action, high-conf plan)──▶ PLAN_PROPOSED ──(confirm)──▶ EXECUTING ──▶ DONE
 *     ▲                                    │  │                          │
 *     │              (amend / new request) │  │ (reject)                 │ (all steps attempted)
 *     └────────────────────────────────────┘  └────────────▶ IDLE       ▼
 *                                                                    (back to IDLE for next turn)
 * </pre>
 */
@Entity
@Table(name = "ai_conversation_exec_state", indexes = {
        @Index(name = "idx_conv_exec_conversation_id", columnList = "conversation_id", unique = true)
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationExecutionState {

    /** Lifecycle states for the agent execution flow. */
    public enum State {
        /** Nothing pending — a normal turn. */
        IDLE,
        /** A plan has been proposed and is awaiting the user's confirm/reject/amend. */
        PLAN_PROPOSED,
        /** The confirmed plan is currently executing. */
        EXECUTING,
        /** Execution finished (all steps attempted; some may have failed under continue-and-report). */
        DONE,
        /** Execution could not proceed (e.g. no auth context, engine error). */
        EXECUTION_FAILED,
        /** The planner needs more information before a plan can be proposed. */
        AWAITING_INFO,
        /** A composite run paused mid-graph awaiting the user's confirm/proceed for a step (Phase 4). */
        AWAITING_STEP_CONFIRM
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "conversation_id", nullable = false, unique = true, length = 64)
    private String conversationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 32)
    private State state;

    /** The proposed plan as JSON (PlanningDtos.ToolPlan) while state == PLAN_PROPOSED; else null. */
    @Lob
    @Column(name = "pending_plan_json")
    private String pendingPlanJson;

    /** The user request that produced the pending plan (for logging / amend context). */
    @Lob
    @Column(name = "pending_request")
    private String pendingRequest;

    /** A paused composite run (PausedRunState JSON) while state == AWAITING_STEP_CONFIRM; else null. */
    @Lob
    @Column(name = "pending_step_json")
    private String pendingStepJson;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
        if (this.state == null) this.state = State.IDLE;
    }
}
