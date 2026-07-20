package co.ke.emtechhousee.emtr.ReconEngine.services;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks coarse-grained, stage-based progress for in-flight reconciliation runs, so a
 * separate endpoint can be polled for a "percentage complete" figure while the blocking
 * /recon/init call is still running for the same module. Percentages are fixed weights per
 * known stage (file loading, matching, persisting, ...), not a precise record-count
 * computation — the true total amount of work isn't known until files have been read.
 */
@Component
public class ReconProgressTracker {

    private final Map<Long, ReconProgress> progressByModuleId = new ConcurrentHashMap<>();

    public void start(Long moduleTypeId) {
        progressByModuleId.put(moduleTypeId,
                new ReconProgress("Starting", 0, "Reconciliation started", Status.RUNNING, Instant.now()));
    }

    public void update(Long moduleTypeId, String stage, int percentage) {
        progressByModuleId.put(moduleTypeId,
                new ReconProgress(stage, percentage, stage, Status.RUNNING, Instant.now()));
    }

    public void complete(Long moduleTypeId, String message) {
        progressByModuleId.put(moduleTypeId,
                new ReconProgress("Completed", 100, message, Status.COMPLETED, Instant.now()));
    }

    public void fail(Long moduleTypeId, String message) {
        ReconProgress previous = progressByModuleId.get(moduleTypeId);
        int lastPercentage = previous != null ? previous.percentage() : 0;
        progressByModuleId.put(moduleTypeId,
                new ReconProgress("Failed", lastPercentage, message, Status.FAILED, Instant.now()));
    }

    /** Null when no run has ever been recorded for this module (never started, or server restarted since). */
    public ReconProgress getProgress(Long moduleTypeId) {
        return progressByModuleId.get(moduleTypeId);
    }

    public enum Status { RUNNING, COMPLETED, FAILED }

    public record ReconProgress(String stage, int percentage, String message, Status status, Instant updatedAt) {}
}
