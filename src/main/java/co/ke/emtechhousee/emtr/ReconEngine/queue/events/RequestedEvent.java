package co.ke.emtechhousee.emtr.ReconEngine.queue.events;

import java.util.List;

public record RequestedEvent(
        String jobId,
        Long moduleTypeId,
        Long sessionId,
        boolean proceedOnFileMiss,
        List<String> dates) {}
