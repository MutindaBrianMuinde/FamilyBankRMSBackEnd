package co.ke.emtechhousee.emtr.ReconEngine.queue;

public enum JobStatus {
    QUEUED,
    WAITING_FOR_LOCK,
    PROCESSING,
    COMPLETED,
    FAILED,
    FILE_MISSING_ACTION_REQUIRED
}