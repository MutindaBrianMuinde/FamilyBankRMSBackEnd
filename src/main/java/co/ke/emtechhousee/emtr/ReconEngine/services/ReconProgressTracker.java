package co.ke.emtechhousee.emtr.ReconEngine.services;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
public class ReconProgressTracker {

    private final SimpMessagingTemplate messagingTemplate;
    private final Map<Long, ReconProgress> progressByModuleId = new ConcurrentHashMap<>();
    private final Map<Long, RangeContext> rangeByModuleId = new ConcurrentHashMap<>();

    /**
     * Call once before looping a multi-date range reconciliation for this module. While a
     * range is active, start/update/complete for this moduleTypeId blend into one continuous
     * 0-100% run — spanning every date — instead of each date's own run resetting to 0% and
     * broadcasting a terminal status that would cut tracking short after the first date.
     */
    public void beginRange(Long moduleTypeId, int totalDates) {
        rangeByModuleId.put(moduleTypeId, new RangeContext(0, totalDates));
    }

    /** Call before each date's executeReconciliation(), with a 0-based index into the range. */
    public void advanceRangeDate(Long moduleTypeId, int index) {
        rangeByModuleId.computeIfPresent(moduleTypeId, (id, ctx) -> new RangeContext(index, ctx.total()));
    }

    /** Clears range tracking. Safe to call even if no range is active (defensive cleanup). */
    public void endRange(Long moduleTypeId) {
        rangeByModuleId.remove(moduleTypeId);
    }

    public void start(Long moduleTypeId) {
        RangeContext range = rangeByModuleId.get(moduleTypeId);
        int percentage = range != null ? rescale(range, 0) : 0;
        store(moduleTypeId, new ReconProgress("Starting", percentage, withRangeSuffix("Reconciliation started", range), Status.RUNNING, Instant.now()));
    }

    public void update(Long moduleTypeId, String stage, int percentage) {
        RangeContext range = rangeByModuleId.get(moduleTypeId);
        int scaled = range != null ? rescale(range, percentage) : percentage;
        store(moduleTypeId, new ReconProgress(stage, scaled, withRangeSuffix(stage, range), Status.RUNNING, Instant.now()));
    }

    public void complete(Long moduleTypeId, String message) {
        RangeContext range = rangeByModuleId.get(moduleTypeId);
        if (range != null && range.index() < range.total() - 1) {
            // This date is done, but more dates remain in the range — report progress within
            // the overall run instead of broadcasting a terminal status that would stop tracking.
            store(moduleTypeId, new ReconProgress("Completed", rescale(range, 100), withRangeSuffix(message, range), Status.RUNNING, Instant.now()));
            return;
        }
        rangeByModuleId.remove(moduleTypeId);
        store(moduleTypeId, new ReconProgress("Completed", 100, message, Status.COMPLETED, Instant.now()));
    }

    public void fail(Long moduleTypeId, String message) {
        // A failure on any date aborts the whole range (RangeHandler's loop doesn't continue
        // past an exception other than a file-miss prompt), so this is always terminal.
        rangeByModuleId.remove(moduleTypeId);
        ReconProgress previous = progressByModuleId.get(moduleTypeId);
        int lastPercentage = previous != null ? previous.percentage() : 0;
        store(moduleTypeId, new ReconProgress("Failed", lastPercentage, message, Status.FAILED, Instant.now()));
    }

    /** Null when no run has ever been recorded for this module (never started, or server restarted since). */
    public ReconProgress getProgress(Long moduleTypeId) {
        return progressByModuleId.get(moduleTypeId);
    }

    private void store(Long moduleTypeId, ReconProgress progress) {
        progressByModuleId.put(moduleTypeId, progress);
        messagingTemplate.convertAndSend("/topic/recon-progress/" + moduleTypeId, progress);
    }

    private int rescale(RangeContext range, int rawPercentage) {
        return (int) Math.round((range.index() * 100.0 + rawPercentage) / range.total());
    }

    private String withRangeSuffix(String message, RangeContext range) {
        if (range == null) {
            return message;
        }
        return message + " (date " + (range.index() + 1) + " of " + range.total() + ")";
    }

    private record RangeContext(int index, int total) {}

    public enum Status { RUNNING, COMPLETED, FAILED }

    public record ReconProgress(String stage, int percentage, String message, Status status, Instant updatedAt) {}
}
