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

    /**
     * The Brain / answering-and-planning LLM. References an {@link AiModelConfig} of type LLM.
     * This is the model used for RAG answering (Phase 1) and, in the agentic tooling layer
     * (Phase 2), for planning, disambiguation and error-recovery. Historically named
     * {@code llmModelId}; the RAG profile UI surfaces it as the "Brain LLM".
     */
    @Column(name = "llm_model_id")
    private UUID llmModelId;

    /**
     * Orchestrator LLM (Phase 2 agentic tooling): the fast/cheap model used for the routing/
     * classification step. References an {@link AiModelConfig} of type LLM. Optional — when null
     * the system falls back to the Brain/{@code llmModelId} for classification.
     */
    @Column(name = "orchestrator_llm_model_id")
    private UUID orchestratorLlmModelId;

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

    // ── Vector store lifecycle (migration support) ──────────────────────────────
    /**
     * The PostgreSQL table holding this profile's vectors. Defaults to "vector_store"
     * for the initial profile; migration creates new tables like "vector_store_<profileId>_<ts>".
     */
    @Column(name = "vector_table", length = 100)
    @Builder.Default
    private String vectorTable = "vector_store";

    /**
     * The embedding dimension this profile's vectors were created with.
     * Stored here so we can detect when a profile activation requires migration.
     */
    @Column(name = "embedding_dimension")
    private Integer embeddingDimension;

    /**
     * The name of the embedding model used to create this profile's vectors.
     * Cached here for display and migration detection.
     */
    @Column(name = "embedding_model_name", length = 200)
    private String embeddingModelName;

    /**
     * Build status for migration tracking.
     * <ul>
     *   <li>READY - vectors are built and servable</li>
     *   <li>BUILDING - migration in progress, old profile still serving</li>
     *   <li>FAILED - last build attempt failed</li>
     *   <li>PENDING - newly created, no vectors yet</li>
     * </ul>
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "build_status", length = 20)
    @Builder.Default
    private RagProfileBuildStatus buildStatus = RagProfileBuildStatus.PENDING;

    /** Timestamp of last successful build completion. */
    @Column(name = "last_build_at")
    private LocalDateTime lastBuildAt;

    /** Human-readable message from last build attempt (success or failure). */
    @Column(name = "build_message", length = 2000)
    private String buildMessage;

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
