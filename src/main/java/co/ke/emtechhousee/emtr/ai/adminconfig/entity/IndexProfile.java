package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Ingest-time settings (Section 10.1 / 10.2). Embedding provider/model/dimension and the
 * chunking strategy live here. Changing any of them invalidates every stored vector, so a
 * profile is <em>replaced</em> through a build-and-swap flow rather than edited in place.
 */
@Entity
@Table(name = "kb_index_profile")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IndexProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IndexProfileStatus status;

    @Column(name = "embedding_provider", length = 50)
    private String embeddingProvider;

    @Column(name = "embedding_model", length = 150)
    private String embeddingModel;

    @Column(name = "embedding_base_url", length = 500)
    private String embeddingBaseUrl;

    @Column(nullable = false)
    private int dimension;

    @Column(name = "batch_size")
    private int batchSize;

    /** HEADING | FIXED_LENGTH | DELIMITER | RECURSIVE | REGEX */
    @Column(name = "chunking_strategy", length = 30)
    private String chunkingStrategy;

    /** JSON blob of strategy parameters (size/overlap, heading level, regex, ...). */
    @Column(name = "chunking_params", columnDefinition = "text")
    private String chunkingParams;

    @Column(name = "vector_table", length = 100)
    private String vectorTable;

    @Column(name = "chunk_count")
    private int chunkCount;

    @Column(name = "created_by", length = 150)
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "promoted_at")
    private LocalDateTime promotedAt;

    /**
     * When the profile was retired. A retired profile keeps its vector table for a grace
     * window (30 days) so it can be un-retired / audited, then a scheduled job drops it.
     */
    @Column(name = "retired_at")
    private LocalDateTime retiredAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (status == null) status = IndexProfileStatus.DRAFT;
    }
}
