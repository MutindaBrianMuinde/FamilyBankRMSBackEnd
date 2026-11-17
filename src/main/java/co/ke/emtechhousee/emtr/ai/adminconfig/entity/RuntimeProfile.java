package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Query-time settings (Section 10.1 / 10.2 of ReconMaster_AI_Architecture.md).
 *
 * <p>These affect the next question and nothing else — top-k, similarity floor, rerank,
 * the chat model and its parameters, the system prompt, and answering behaviour. They are
 * edited freely and reversibly, so exactly one row carries {@code isCurrent = true} and the
 * {@code version} is bumped on every save.
 */
@Entity
@Table(name = "kb_runtime_profile")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuntimeProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false)
    private int version;

    @Column(name = "is_current", nullable = false)
    @Builder.Default
    private boolean current = true;

    // ── Retrieval ────────────────────────────────────────────────────────────
    @Column(name = "top_k", nullable = false)
    private int topK;

    @Column(name = "similarity_floor", nullable = false)
    private double similarityFloor;

    @Column(name = "rerank_enabled", nullable = false)
    private boolean rerankEnabled;

    @Column(name = "rerank_model", length = 150)
    private String rerankModel;

    // ── Chat model ───────────────────────────────────────────────────────────
    @Column(name = "chat_provider", length = 50)
    private String chatProvider;

    @Column(name = "chat_model", length = 150)
    private String chatModel;

    @Column(name = "chat_base_url", length = 500)
    private String chatBaseUrl;

    @Column(name = "temperature")
    private double temperature;

    @Column(name = "max_output_tokens")
    private int maxOutputTokens;

    @Column(name = "timeout_ms")
    private int timeoutMs;

    @Column(name = "context_window")
    private long contextWindow;

    @Column(name = "supports_tools")
    private boolean supportsTools;

    @Column(name = "supports_json_schema")
    private boolean supportsJsonSchema;

    @Column(name = "supports_streaming")
    private boolean supportsStreaming;

    // ── Answering ────────────────────────────────────────────────────────────
    @Column(name = "system_prompt", columnDefinition = "text")
    private String systemPrompt;

    @Column(name = "no_answer_message", columnDefinition = "text")
    private String noAnswerMessage;

    @Column(name = "citations_enabled", nullable = false)
    private boolean citationsEnabled;

    @Column(name = "history_depth")
    private int historyDepth;

    @Column(name = "rate_limit_per_user")
    private int rateLimitPerUser;

    @Column(name = "data_residency_local_only", nullable = false)
    private boolean dataResidencyLocalOnly;

    // ── Audit ────────────────────────────────────────────────────────────────
    @Column(name = "changed_by", length = 150)
    private String changedBy;

    @Column(name = "changed_at")
    private LocalDateTime changedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        if (changedAt == null) changedAt = LocalDateTime.now();
    }
}
