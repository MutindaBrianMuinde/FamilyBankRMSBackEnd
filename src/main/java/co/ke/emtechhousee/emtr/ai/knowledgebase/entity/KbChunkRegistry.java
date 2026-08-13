package co.ke.emtechhousee.emtr.ai.knowledgebase.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
    name = "kb_chunk_registry",
    uniqueConstraints = @UniqueConstraint(columnNames = {"doc_id", "section"})
)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KbChunkRegistry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    /** Stable identifier for the source document, e.g. "system-configurations/summary-configurations.user-guide" */
    @Column(name = "doc_id", nullable = false, length = 300)
    private String docId;

    /** H2 heading text that was chunked, e.g. "Overview" */
    @Column(nullable = false, length = 500)
    private String section;

    /** SHA-256 hex of the normalised chunk text — drives change detection */
    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(length = 50)
    private String version;

    @Column(name = "last_ingested", nullable = false)
    private LocalDateTime lastIngested;

    /** UUID of the corresponding row in Spring AI's vector_store table */
    @Column(name = "vector_id")
    private UUID vectorId;

    /** False when the section was removed from the source doc on a subsequent ingest */
    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    /** Embedding model used — detects staleness after a provider switch */
    @Column(name = "embedding_model", nullable = false, length = 100)
    private String embeddingModel;

    /** Output dimension of the embedding model — e.g. 1024 for bge-m3 */
    @Column(name = "embedding_dim", nullable = false)
    private int embeddingDim;

    @PrePersist
    protected void onCreate() {
        if (lastIngested == null) lastIngested = LocalDateTime.now();
    }
}
