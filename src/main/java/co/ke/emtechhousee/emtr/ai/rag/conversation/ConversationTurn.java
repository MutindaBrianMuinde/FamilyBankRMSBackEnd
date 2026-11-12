package co.ke.emtechhousee.emtr.ai.rag.conversation;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * One persisted message in a conversation (Phase 5/6 — server-side conversation memory).
 *
 * <p>Conversations are keyed by a stable, client-generated {@code conversationId} (distinct from the
 * per-request {@code sessionId} used only for WebSocket response routing). Turns are appended in
 * order and read back oldest-first via {@code seq}.
 *
 * <h3>Roles</h3>
 * <ul>
 *   <li>{@code user} — a message typed by the user</li>
 *   <li>{@code assistant} — the assistant's reply text (for plans/clarifications we store the
 *       human-readable summary/question, so the model can reason about what it previously proposed)</li>
 *   <li>{@code summary} — a synthetic entry produced by auto-compaction that condenses older turns.
 *       Replayed to the model as prior-context, it lets a long conversation stay within budget.</li>
 * </ul>
 */
@Entity
@Table(name = "ai_conversation_turn",
        indexes = @Index(name = "idx_conv_turn_conv_seq", columnList = "conversation_id, seq"))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationTurn {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    /** Stable client-generated conversation key (NOT the per-request WebSocket sessionId). */
    @Column(name = "conversation_id", nullable = false, length = 64)
    private String conversationId;

    /** Monotonic per-conversation ordering index (0-based, assigned on append). */
    @Column(name = "seq", nullable = false)
    private long seq;

    /** "user" | "assistant" | "summary". */
    @Column(name = "role", nullable = false, length = 16)
    private String role;

    /** The message text. Summaries store the condensed synopsis here. */
    @Lob
    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /**
     * Owning user id (nullable — anonymous / pre-history turns have no owner).
     * Set by {@link ConversationStore#appendWithUser} when a userId is known.
     */
    @Column(name = "user_id")
    private Long userId;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
