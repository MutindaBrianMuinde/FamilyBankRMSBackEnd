package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums;

public enum RunOutcome {
    RUNNING,
    COMPLETED,
    FAILED,
    FILE_MISSING,
    DATE_MISMATCH,
    BLOCKED_BY_PRECONDITION,
    SKIPPED_ALREADY_DONE,
    SKIPPED_NON_WORKING_DAY,
    BUSY,
    INTERRUPTED
}
