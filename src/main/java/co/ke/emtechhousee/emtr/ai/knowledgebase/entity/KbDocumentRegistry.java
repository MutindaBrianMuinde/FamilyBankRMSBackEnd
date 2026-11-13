package co.ke.emtechhousee.emtr.ai.knowledgebase.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Document-level registry for uploaded knowledge base documents.
 * 
 * <p>Provides quick existence checks and document metadata without scanning all chunks.
 * Each document maps to multiple chunks in {@link KbChunkRegistry}.
 */
@Entity
@Table(name = "kb_document_registry")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KbDocumentRegistry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    /** Stable identifier matching chunks, e.g. "client/gl-maintenance-technical" */
    @Column(name = "doc_id", nullable = false, unique = true, length = 300)
    private String docId;

    /** Original filename as uploaded, e.g. "gl-maintenance.technical.md" */
    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    /**
     * Path to the persisted source file, relative to the configured KB storage root
     * (see {@code ai.kb.storage-dir}). The raw file is kept on disk so the corpus can be
     * re-chunked / re-embedded (e.g. on a chunking or embedding-model change) without asking
     * the user to re-upload. Null for PRODUCT docs that come from the classpath.
     */
    @Column(name = "file_path", length = 1000)
    private String filePath;

    /** Document classification for retrieval filtering: user_guide | technical */
    @Column(name = "doc_type", nullable = false, length = 50)
    private String docType;

    /** Corpus: CLIENT (UI uploads) or PRODUCT (classpath) */
    @Column(nullable = false, length = 20)
    @Builder.Default
    private String source = "CLIENT";

    /** Username who uploaded the document */
    @Column(name = "uploaded_by", nullable = false, length = 100)
    private String uploadedBy;

    /** When the document was first uploaded */
    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;

    /** When the document was last re-ingested (may differ from uploadedAt on updates) */
    @Column(name = "last_ingested_at", nullable = false)
    private LocalDateTime lastIngestedAt;

    /** Number of active chunks for this document */
    @Column(name = "total_chunks", nullable = false)
    @Builder.Default
    private int totalChunks = 0;

    /** ACTIVE | PROCESSING | FAILED */
    @Column(nullable = false, length = 20)
    @Builder.Default
    private String status = "ACTIVE";

    /** SHA-256 of the entire file content for quick full-file change detection */
    @Column(name = "file_hash", nullable = false, length = 64)
    private String fileHash;

    @PrePersist
    protected void onCreate() {
        if (uploadedAt == null) uploadedAt = LocalDateTime.now();
        if (lastIngestedAt == null) lastIngestedAt = LocalDateTime.now();
    }
}
