package co.ke.emtechhousee.emtr.ai.rag.attachment;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A short-lived file the user attached to an AI chat turn (Phase: file attachment).
 *
 * <p>Attachments are transient by design: the bytes live on disk under {@link #storagePath} and this
 * row holds only metadata + ownership. They are:
 * <ul>
 *   <li><b>Owner-scoped</b> ({@link #ownerUserId}) — a user can only reference their own uploads,
 *       enforced at retrieval; this matches the system's "always act as the requesting user" model.</li>
 *   <li><b>Conversation-scoped</b> ({@link #conversationId}) — tied to the chat they were added to.</li>
 *   <li><b>Per-turn / not durable</b> — consumed into a single turn's multimodal prompt, never folded
 *       into persistent conversation history (that would re-cost the token budget every turn), and
 *       purged after use / after a TTL.</li>
 * </ul>
 */
@Entity
@Table(name = "ai_chat_attachment", indexes = {
        @Index(name = "idx_chat_attachment_owner", columnList = "owner_user_id"),
        @Index(name = "idx_chat_attachment_conversation", columnList = "conversation_id"),
        @Index(name = "idx_chat_attachment_created", columnList = "created_at")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatAttachment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    /** The user who uploaded this — the only user allowed to reference it. */
    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    /** The conversation this attachment belongs to. */
    @Column(name = "conversation_id", length = 64)
    private String conversationId;

    /** Original filename (sanitised for display only — never used to build the storage path). */
    @Column(name = "filename", length = 255)
    private String filename;

    /** Server-verified content type (from magic-byte sniffing, not the client's declared MIME). */
    @Column(name = "content_type", length = 100, nullable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    /** Absolute path to the stored bytes on disk. */
    @Column(name = "storage_path", length = 500, nullable = false)
    private String storagePath;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** True once this attachment has been consumed into a turn (eligible for purge). */
    @Column(name = "consumed", nullable = false)
    @Builder.Default
    private boolean consumed = false;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
