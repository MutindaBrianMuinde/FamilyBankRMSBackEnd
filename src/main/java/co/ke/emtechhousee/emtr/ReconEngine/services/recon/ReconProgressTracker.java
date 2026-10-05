package co.ke.emtechhousee.emtr.ReconEngine.services.recon;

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


    public void beginRange(Long moduleTypeId, int totalDates) {
        rangeByModuleId.put(moduleTypeId, new RangeContext(0, totalDates));
    }

    public void advanceRangeDate(Long moduleTypeId, int index) {
        rangeByModuleId.computeIfPresent(moduleTypeId, (id, ctx) -> new RangeContext(index, ctx.total()));
    }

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
            store(moduleTypeId, new ReconProgress("Completed", rescale(range, 100), withRangeSuffix(message, range), Status.RUNNING, Instant.now()));
            return;
        }
        rangeByModuleId.remove(moduleTypeId);
        store(moduleTypeId, new ReconProgress("Completed", 100, message, Status.COMPLETED, Instant.now()));
    }

    public void fail(Long moduleTypeId, String message) {
        rangeByModuleId.remove(moduleTypeId);
        ReconProgress previous = progressByModuleId.get(moduleTypeId);
        int lastPercentage = previous != null ? previous.percentage() : 0;
        store(moduleTypeId, new ReconProgress("Failed", lastPercentage, message, Status.FAILED, Instant.now()));
    }

    public void awaitingDateDecision(Long moduleTypeId) {
        ReconProgress previous = progressByModuleId.get(moduleTypeId);
        int percentage = previous != null ? previous.percentage() : 0;
        store(moduleTypeId, new ReconProgress("Awaiting date decision", percentage, "Core transaction dates do not match the recon date. Awaiting decision to proceed or cancel.", Status.AWAITING_DATE_DECISION, Instant.now()));
    }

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

    public enum Status { RUNNING, COMPLETED, FAILED, AWAITING_DATE_DECISION }

    public record ReconProgress(String stage, int percentage, String message, Status status, Instant updatedAt) {}
}
