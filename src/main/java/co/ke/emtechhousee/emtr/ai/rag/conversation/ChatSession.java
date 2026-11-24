package co.ke.emtechhousee.emtr.ai.rag.conversation;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Index record for a user's AI chat session. One row per conversation — keyed by the same
 * stable {@code conversationId} used by {@link ConversationTurn}. Provides title, preview,
 * turn count, and soft-delete support for the chat history API.
 *
 * <p>Created (or touched) on the first message of a new conversation by
 * {@link ChatSessionService#registerOrTouch}. Never mutated by the core AI pipeline
 * directly — only via {@link ChatSessionService}.
 */
@Entity
@Table(name = "ai_chat_session",
        indexes = {
            @Index(name = "idx_chat_session_user", columnList = "user_id"),
            @Index(name = "idx_chat_session_conv_id", columnList = "conversation_id", unique = true)
        })
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "conversation_id", nullable = false, unique = true, length = 64)
    private String conversationId;

    /** FK to user_config.id — the authenticated user who owns this conversation. */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Human-readable title, auto-derived from the first user message or set via PATCH. */
    @Column(name = "title", length = 200)
    private String title;

    /**
     * Short preview of the latest assistant reply (≤300 chars).
     * Set once by {@link ChatSessionService#updatePreviewIfAbsent}; not updated on every turn
     * to avoid a write on every response.
     */
    @Column(name = "preview", length = 300)
    private String preview;

    /** Count of persisted turns (user + assistant, not summaries). Incremented on each append. */
    @Column(name = "turn_count", nullable = false)
    @Builder.Default
    private int turnCount = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Null = active; non-null = soft-deleted at this instant. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
