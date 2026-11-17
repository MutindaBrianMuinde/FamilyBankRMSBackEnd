package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Tracks asynchronous batch embedding jobs submitted to Google's Gemini Batch API.
 *
 * <p>The Gemini Batch API processes embeddings asynchronously with:
 * <ul>
 *   <li>50% cost reduction vs real-time API</li>
 *   <li>Up to 1M rows per batch job</li>
 *   <li>Target turnaround: 24 hours (usually much faster)</li>
 * </ul>
 *
 * <p>Lifecycle:
 * <pre>
 * PENDING → SUBMITTED → RUNNING → SUCCEEDED/FAILED/CANCELLED/EXPIRED
 * </pre>
 *
 * @see GeminiBatchJobStatus
 */
@Entity
@Table(name = "kb_gemini_batch_job", indexes = {
        @Index(name = "idx_gemini_batch_status", columnList = "status"),
        @Index(name = "idx_gemini_batch_ingestion_job", columnList = "ingestion_job_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GeminiBatchJob {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    /**
     * Google's batch job name/ID returned from the Batch API.
     * Format: "batches/{batch-id}"
     */
    @Column(name = "google_batch_name", length = 200)
    private String googleBatchName;

    /**
     * Reference to the parent ingestion job that triggered this batch.
     * Used to correlate progress updates back to the document upload flow.
     */
    @Column(name = "ingestion_job_id", length = 100)
    private String ingestionJobId;

    /**
     * The document ID being processed (for single-doc batches).
     * Null if this batch spans multiple documents.
     */
    @Column(name = "doc_id", length = 200)
    private String docId;

    /**
     * Current status of the batch job.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    @Builder.Default
    private GeminiBatchJobStatus status = GeminiBatchJobStatus.PENDING;

    /**
     * Total number of embedding requests in this batch.
     */
    @Column(name = "total_requests")
    private Integer totalRequests;

    /**
     * Number of requests that succeeded.
     */
    @Column(name = "succeeded_requests")
    @Builder.Default
    private Integer succeededRequests = 0;

    /**
     * Number of requests that failed.
     */
    @Column(name = "failed_requests")
    @Builder.Default
    private Integer failedRequests = 0;

    /**
     * Human-readable status message or error detail.
     */
    @Column(name = "status_message", length = 1000)
    private String statusMessage;

    /**
     * The embedding model used for this batch (e.g., "gemini-embedding-2").
     */
    @Column(name = "embedding_model", length = 100)
    private String embeddingModel;

    /**
     * Output dimension for the embeddings.
     */
    @Column(name = "embedding_dimension")
    private Integer embeddingDimension;

    /**
     * The API key used (reference to model config, not the actual key).
     */
    @Column(name = "model_config_id")
    private UUID modelConfigId;

    /**
     * JSON serialization of the batch request (for retry/debugging).
     * Stored as TEXT to handle large payloads.
     */
    @Column(name = "request_payload", columnDefinition = "TEXT")
    private String requestPayload;

    /**
     * JSON mapping from request key → chunk info: {docId, vectorId, section, contentHash, docType}.
     * Persisted so result processing can reconstruct chunk registry entries after a restart.
     * Format: { "chunk-0": {"docId":"...", "vectorId":"...", ...}, ... }
     */
    @Column(name = "chunk_mapping_json", columnDefinition = "TEXT")
    private String chunkMappingJson;

    /**
     * Name of the result file from Google (for file-based responses).
     * Format: "files/{file-id}"
     */
    @Column(name = "result_file_name", length = 200)
    private String resultFileName;

    /**
     * When the batch was created locally.
     */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /**
     * When the batch was submitted to Google.
     */
    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    /**
     * When the batch completed (success, failure, or cancellation).
     */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /**
     * Last time we polled Google for status.
     */
    @Column(name = "last_polled_at")
    private LocalDateTime lastPolledAt;

    /**
     * Number of times we've polled for status.
     */
    @Column(name = "poll_count")
    @Builder.Default
    private Integer pollCount = 0;

    /**
     * User who initiated the batch job.
     */
    @Column(name = "created_by", length = 150)
    private String createdBy;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    /**
     * Calculate progress percentage (0-100).
     */
    public int getProgressPercent() {
        if (totalRequests == null || totalRequests == 0) return 0;
        int processed = (succeededRequests != null ? succeededRequests : 0) + 
                        (failedRequests != null ? failedRequests : 0);
        return Math.min(100, (processed * 100) / totalRequests);
    }

    /**
     * Check if the job is in a terminal state.
     */
    public boolean isTerminal() {
        return status == GeminiBatchJobStatus.SUCCEEDED ||
               status == GeminiBatchJobStatus.FAILED ||
               status == GeminiBatchJobStatus.CANCELLED ||
               status == GeminiBatchJobStatus.EXPIRED;
    }
}
