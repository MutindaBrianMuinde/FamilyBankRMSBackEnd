package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A composable, savable RAG profile (Section 10.x).
 *
 * <p>Unlike the singleton {@link RuntimeProfile}, many RagProfiles can be saved side by side
 * and exactly one is {@code active} at a time. A profile is a <em>composition</em> of existing
 * registry rows rather than a copy of their settings:
 * <ul>
 *   <li>{@code embeddingModelId} → an {@link AiModelConfig} of type EMBEDDING</li>
 *   <li>{@code llmModelId}       → an {@link AiModelConfig} of type LLM</li>
 *   <li>{@code rerankModelId}    → an {@link AiModelConfig} of type RERANKER (only when {@code rerankEnabled})</li>
 *   <li>{@code chunkingStrategyId} → a {@link ChunkingStrategy}</li>
 * </ul>
 *
 * <p>"Building" / activating a profile makes its referenced models the pipeline defaults and
 * folds its query-time settings into the current {@link RuntimeProfile}, so the running system
 * reflects the chosen profile without a redeploy.
 */
@Entity
@Table(name = "kb_rag_profile")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 1000)
    private String description;

    // ── Model composition (references into the model registry) ──────────────────
    @Column(name = "embedding_model_id")
    private UUID embeddingModelId;

    @Column(name = "llm_model_id")
    private UUID llmModelId;

    @Column(name = "rerank_enabled", nullable = false)
    @Builder.Default
    private boolean rerankEnabled = false;

    @Column(name = "rerank_model_id")
    private UUID rerankModelId;

    @Column(name = "chunking_strategy_id")
    private UUID chunkingStrategyId;

    // ── Query-time tuning carried by the profile ────────────────────────────────
    @Column(name = "top_k")
    @Builder.Default
    private int topK = 8;

    @Column(name = "similarity_floor")
    @Builder.Default
    private double similarityFloor = 0.62;

    @Column(name = "system_prompt", columnDefinition = "text")
    private String systemPrompt;

    // ── Lifecycle ───────────────────────────────────────────────────────────────
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = false;

    @Column(name = "created_by", length = 150)
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "activated_at")
    private LocalDateTime activatedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (updatedAt == null) updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
