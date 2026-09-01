package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

/**
 * Lifecycle of an index profile (Section 10.2 / blue-green in 10.10).
 * The old profile keeps serving while a new one moves DRAFT → BUILDING → VERIFYING → ACTIVE.
 */
public enum IndexProfileStatus {
    DRAFT,
    BUILDING,
    VERIFYING,
    ACTIVE,
    RETIRED,
    FAILED
}
