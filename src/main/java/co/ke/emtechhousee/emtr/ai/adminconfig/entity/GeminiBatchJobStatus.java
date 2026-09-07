package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

/**
 * Status values for Gemini Batch API jobs.
 * 
 * <p>Mirrors Google's batch job states with additional local states for our tracking.
 *
 * @see <a href="https://ai.google.dev/gemini-api/docs/batch-api">Gemini Batch API</a>
 */
public enum GeminiBatchJobStatus {

    /**
     * Job created locally but not yet submitted to Google.
     */
    PENDING,

    /**
     * Job has been submitted to Google and is waiting to be processed.
     * Maps to Google's JOB_STATE_PENDING.
     */
    SUBMITTED,

    /**
     * Job is currently being processed by Google.
     * Maps to Google's JOB_STATE_RUNNING.
     */
    RUNNING,

    /**
     * Job completed successfully. Results are available.
     * Maps to Google's JOB_STATE_SUCCEEDED.
     */
    SUCCEEDED,

    /**
     * Job failed. Check statusMessage for error details.
     * Maps to Google's JOB_STATE_FAILED.
     */
    FAILED,

    /**
     * Job was cancelled by the user.
     * Maps to Google's JOB_STATE_CANCELLED.
     */
    CANCELLED,

    /**
     * Job expired due to timeout (>48 hours pending/running).
     * Maps to Google's JOB_STATE_EXPIRED.
     */
    EXPIRED,

    /**
     * Results are being processed locally (embeddings being stored to vector DB).
     */
    PROCESSING_RESULTS
}
