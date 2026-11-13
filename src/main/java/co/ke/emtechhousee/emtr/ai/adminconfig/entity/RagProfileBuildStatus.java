package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

/**
 * Build status for RAG profile vector store lifecycle.
 */
public enum RagProfileBuildStatus {
    /** Newly created profile, no vectors built yet. */
    PENDING,

    /** Vectors are built and the profile is servable. */
    READY,

    /** Migration/rebuild in progress; old profile continues serving. */
    BUILDING,

    /** Last build attempt failed; see buildMessage for details. */
    FAILED
}
