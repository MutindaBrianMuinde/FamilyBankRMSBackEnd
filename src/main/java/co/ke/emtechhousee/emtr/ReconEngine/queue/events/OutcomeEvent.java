package co.ke.emtechhousee.emtr.ReconEngine.queue.events;

import java.util.List;
import java.util.Map;

public record OutcomeEvent(
        String jobId,
        String userId,
        OutcomeType type,
        String message,
        List<Map<String, String>> missingFiles
) {
    public OutcomeEvent (String jobId, String userId, OutcomeType type, String message) {
        this(jobId, userId, type, message, null);
    }
}
