-- Phase: AI chat history — user ownership + session index
-- Run once on each environment before deploying the corresponding application build.
-- All statements are idempotent (IF NOT EXISTS / ADD COLUMN IF NOT EXISTS).

-- Optional: enable trigram extension for fast title search (requires superuser).
-- If not available, the JPQL ILIKE query in ChatSessionRepository is used instead.
-- CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- 1. Add nullable user_id to existing conversation turn table
--    (back-fills NULL for prior anonymous turns — use ChatSessionService.backfillUserId for ops)
ALTER TABLE ai_conversation_turn ADD COLUMN IF NOT EXISTS user_id BIGINT;

-- Index for per-user turn queries
CREATE INDEX IF NOT EXISTS idx_ai_conv_turn_user_id
    ON ai_conversation_turn (user_id)
    WHERE user_id IS NOT NULL;

-- 2. Chat session index table (one row per conversation, owned by a user)
CREATE TABLE IF NOT EXISTS ai_chat_session (
    id              UUID         PRIMARY KEY,
    conversation_id VARCHAR(64)  NOT NULL,
    user_id         BIGINT       NOT NULL,
    title           VARCHAR(200),
    preview         VARCHAR(300),
    turn_count      INTEGER      NOT NULL DEFAULT 0,
    created_at      TIMESTAMP    NOT NULL,
    updated_at      TIMESTAMP    NOT NULL,
    deleted_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_chat_session_conv_id
    ON ai_chat_session (conversation_id);

CREATE INDEX IF NOT EXISTS idx_chat_session_user
    ON ai_chat_session (user_id);

CREATE INDEX IF NOT EXISTS idx_ai_chat_session_user_deleted
    ON ai_chat_session (user_id, deleted_at);
