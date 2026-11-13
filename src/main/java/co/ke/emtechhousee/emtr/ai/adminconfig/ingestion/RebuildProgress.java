package co.ke.emtechhousee.emtr.ai.adminconfig.ingestion;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Live snapshot of an index-profile rebuild (build-and-swap, Section 10.4/10.10).
 *
 * <p>Held in memory by {@code IndexRebuildService} and pushed over STOMP on
 * {@code /topic/ai.rebuild.{profileId}} on every phase transition, so the admin UI can
 * show the clear → re-embed → verify progression live without polling.
 *
 * <p>The {@code phase} mirrors the human-visible steps of a rebuild:
 * <ul>
 *   <li>{@code STARTING}       — worker picked up the job</li>
 *   <li>{@code CLEARING}       — dropping/clearing the target vector table's existing embeddings</li>
 *   <li>{@code RE_EMBEDDING}   — re-embedding the knowledge base into the new profile</li>
 *   <li>{@code VERIFYING}      — profile built, ready to promote</li>
 *   <li>{@code COMPLETED}      — terminal success</li>
 *   <li>{@code FAILED}         — terminal failure</li>
 * </ul>
 */
@Data
public class RebuildProgress {

    /** Phase constants — also used by the frontend to detect terminal states. */
    public static final String STARTING = "STARTING";
    public static final String CLEARING = "CLEARING";
    public static final String RE_EMBEDDING = "RE_EMBEDDING";
    public static final String VERIFYING = "VERIFYING";
    public static final String COMPLETED = "COMPLETED";
    public static final String FAILED = "FAILED";

    private final String profileId;
    private final String profileName;
    private final LocalDateTime startedAt = LocalDateTime.now();

    /** STARTING | CLEARING | RE_EMBEDDING | VERIFYING | COMPLETED | FAILED */
    private volatile String phase = STARTING;

    /** Human-readable status line for the UI (e.g. "Re-embedding 120 / 340 chunks"). */
    private volatile String message = "Preparing rebuild…";

    /** 0–100 overall progress. */
    private volatile int percent = 0;

    private volatile int chunksTotal = 0;
    private volatile int chunksDone = 0;

    public RebuildProgress(String profileId, String profileName) {
        this.profileId = profileId;
        this.profileName = profileName;
    }

    /** True once the rebuild has reached a terminal phase. */
    public boolean isTerminal() {
        return COMPLETED.equals(phase) || FAILED.equals(phase);
    }
}
