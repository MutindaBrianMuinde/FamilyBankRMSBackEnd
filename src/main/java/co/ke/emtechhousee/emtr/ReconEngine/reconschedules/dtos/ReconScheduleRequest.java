package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;

public record ReconScheduleRequest(
        Long moduleTypeId, Long sessionId,
        ScheduleFrequency frequency, LocalTime timeOfDay,
        Set<DayOfWeek> daysOfWeek, Integer dayOfMonth, Boolean lastDayOfMonth,
        LocalDate activeFrom, LocalDate activeUntil,
        Boolean skipWeekends, Set<LocalDate> skipDates,
        ReconDateMode reconDateMode, Integer rangeDays,
        ProceedPolicy onFileMiss, ProceedPolicy onDateMismatch,
        Set<String> recipientEmails,
        MisfirePolicy misfirePolicy, Integer misfireGraceMinutes,
        Integer maxRetries, Integer retryDelayMinutes
) {}