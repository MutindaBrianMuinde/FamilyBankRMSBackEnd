package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.*;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ReconSchedule;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.NextRunCalculator;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import java.util.TreeSet;

public record ReconScheduleResponse(
        Long id, Long moduleTypeId, String moduleName, Long sessionId, String sessionName,
        ScheduleFrequency frequency, LocalTime timeOfDay, Set<DayOfWeek> daysOfWeek,
        Integer dayOfMonth, boolean lastDayOfMonth, LocalDate activeFrom, LocalDate activeUntil,
        boolean skipWeekends, Set<LocalDate> skipDates, ReconDateMode reconDateMode, Integer rangeDays,
        ProceedPolicy onFileMiss, ProceedPolicy onDateMismatch, Set<String> recipientEmails,
        MisfirePolicy misfirePolicy, int misfireGraceMinutes, int maxRetries, int retryDelayMinutes,
        ScheduleStatus status, LocalDateTime nextRunAt, LocalDateTime lastRunAt, RunOutcome lastRunOutcome,
        String createdBy, LocalDateTime createdAt, String updatedBy, LocalDateTime updatedAt) {

    public static ReconScheduleResponse from(ReconSchedule s) {
        ModuleSession session = s.getSession();
        return new ReconScheduleResponse(
                s.getId(), s.getModuleType().getId(), s.getModuleType().getModuleName(),
                session == null ? null : session.getId(), session == null ? null : session.getSessionName(),
                s.getFrequency(), s.getTimeOfDay(), NextRunCalculator.parseDays(s.getDaysOfWeek()),
                s.getDayOfMonth(), s.isLastDayOfMonth(), s.getActiveFrom(), s.getActiveUntil(),
                s.isSkipWeekends(), new TreeSet<>(s.getSkipDates()), s.getReconDateMode(), s.getRangeDays(),
                s.getOnFileMiss(), s.getOnDateMismatch(), new TreeSet<>(s.getRecipientEmails()),
                s.getMisfirePolicy(), s.getMisfireGraceMinutes(), s.getMaxRetries(), s.getRetryDelayMinutes(),
                s.getStatus(), s.getNextRunAt(), s.getLastRunAt(), s.getLastRunOutcome(),
                s.getCreatedBy(), s.getCreatedAt(), s.getUpdatedBy(), s.getUpdatedAt());
    }
}