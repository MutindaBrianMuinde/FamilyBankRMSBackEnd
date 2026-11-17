package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.GeminiBatchJob;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.GeminiBatchJobStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for Gemini Batch API job tracking.
 */
public interface GeminiBatchJobRepository extends JpaRepository<GeminiBatchJob, UUID> {

    /**
     * Find jobs by status, ordered by creation time.
     */
    List<GeminiBatchJob> findByStatusOrderByCreatedAtAsc(GeminiBatchJobStatus status);

    /**
     * Find jobs that need polling (SUBMITTED or RUNNING, not recently polled).
     */
    @Query("""
            SELECT j FROM GeminiBatchJob j 
            WHERE j.status IN ('SUBMITTED', 'RUNNING') 
            AND (j.lastPolledAt IS NULL OR j.lastPolledAt < :cutoff)
            ORDER BY j.createdAt ASC
            """)
    List<GeminiBatchJob> findJobsNeedingPoll(LocalDateTime cutoff);

    /**
     * Find jobs associated with an ingestion job.
     */
    List<GeminiBatchJob> findByIngestionJobIdOrderByCreatedAtAsc(String ingestionJobId);

    /**
     * Find the most recent job for a document.
     */
    Optional<GeminiBatchJob> findFirstByDocIdOrderByCreatedAtDesc(String docId);

    /**
     * Find by Google's batch name.
     */
    Optional<GeminiBatchJob> findByGoogleBatchName(String googleBatchName);

    /**
     * Count active (non-terminal) jobs.
     */
    @Query("SELECT COUNT(j) FROM GeminiBatchJob j WHERE j.status IN ('PENDING', 'SUBMITTED', 'RUNNING', 'PROCESSING_RESULTS')")
    long countActiveJobs();

    /**
     * Find all non-terminal jobs.
     */
    @Query("SELECT j FROM GeminiBatchJob j WHERE j.status IN ('PENDING', 'SUBMITTED', 'RUNNING', 'PROCESSING_RESULTS') ORDER BY j.createdAt ASC")
    List<GeminiBatchJob> findActiveJobs();

    /**
     * Find completed jobs older than the specified time (for cleanup).
     */
    @Query("SELECT j FROM GeminiBatchJob j WHERE j.status IN ('SUCCEEDED', 'FAILED', 'CANCELLED', 'EXPIRED') AND j.completedAt < :before")
    List<GeminiBatchJob> findCompletedJobsBefore(LocalDateTime before);
}
