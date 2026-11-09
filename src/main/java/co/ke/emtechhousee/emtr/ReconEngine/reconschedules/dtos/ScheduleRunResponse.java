package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunOutcome;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunTrigger;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ScheduleRun;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record ScheduleRunResponse(
        Long id, Long scheduleId, RunTrigger triggerType, LocalDateTime scheduledFor, int attempt,
        LocalDate reconDate, LocalDate rangeStart, LocalDate rangeEnd, RunOutcome outcome,
        LocalDateTime startedAt, LocalDateTime finishedAt, String message, String nodeId,
        String triggeredBy, LocalDateTime nextRetryAt, LocalDateTime notifiedAt) {

    public static ScheduleRunResponse from(ScheduleRun r) {
        return new ScheduleRunResponse(r.getId(), r.getSchedule().getId(), r.getTriggerType(), r.getScheduledFor(),
                r.getAttempt(), r.getReconDate(), r.getRangeStart(), r.getRangeEnd(), r.getOutcome(),
                r.getStartedAt(), r.getFinishedAt(), r.getMessage(), r.getNodeId(), r.getTriggeredBy(),
                r.getNextRetryAt(), r.getNotifiedAt());
    }
}