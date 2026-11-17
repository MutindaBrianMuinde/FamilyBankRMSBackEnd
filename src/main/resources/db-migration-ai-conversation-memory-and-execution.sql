-- Migration: AI assistant conversation memory (Phase: context management) + execution state (Phase 6)
-- Postgres. Safe to run before deploying the new code. In dev, Hibernate ddl-auto=update also
-- creates these; this script exists for explicit/prod schema parity with the rest of the project.

-- ── Conversation turns (durable, compactable conversation history) ──────────────────────────────
CREATE TABLE IF NOT EXISTS ai_conversation_turn (
    id              UUID PRIMARY KEY,
    conversation_id VARCHAR(64) NOT NULL,
    seq             BIGINT      NOT NULL,           -- 0-based ordering within a conversation
    role            VARCHAR(32) NOT NULL,           -- user | assistant | summary
    content         TEXT,
    created_at      TIMESTAMP   NOT NULL
);

-- Fast ordered load + the (conversation_id, seq) access pattern used by ConversationStore.
CREATE INDEX IF NOT EXISTS idx_ai_conversation_turn_conv_seq
    ON ai_conversation_turn (conversation_id, seq);

-- ── Per-conversation execution state machine + pending (proposed) plan (Phase 6) ────────────────
CREATE TABLE IF NOT EXISTS ai_conversation_exec_state (
    id                UUID PRIMARY KEY,
    conversation_id   VARCHAR(64) NOT NULL,
    state             VARCHAR(32) NOT NULL,         -- IDLE|PLAN_PROPOSED|EXECUTING|DONE|EXECUTION_FAILED|AWAITING_INFO
    pending_plan_json TEXT,                         -- serialized PlanningDtos.ToolPlan while PLAN_PROPOSED
    pending_request   TEXT,
    updated_at        TIMESTAMP   NOT NULL
);

-- One state row per conversation.
CREATE UNIQUE INDEX IF NOT EXISTS idx_conv_exec_conversation_id
    ON ai_conversation_exec_state (conversation_id);
