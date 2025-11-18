package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.dtos;

import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.service.ValidHandlerKey;
import jakarta.validation.constraints.*;

import java.util.List;

public record ScheduleConfigDto(
        @NotNull(message = "sourceLocationId is required")
        Long sourceLocationId,
        @NotBlank(message = "handlerKey is required")
        @Size(max = 100, message = "handlerKey too long")
        @ValidHandlerKey
        String handlerKey,
        @NotNull(message = "pullMode is required")
        ScheduleConfig.PullMode pullMode,
        @NotNull(message = "targetType is required")
        ScheduleConfig.TargetType targetType,

        @Pattern(
                regexp = "^$|^([0-1]?[0-9]|2[0-3]):[0-5][0-9]$",
                message = "dailyPullTime must be HH:mm or empty"
        )
        String dailyPullTime,

        @Pattern(
                regexp = "^$|^(\\*|\\d{1,2})(/\\d+)?(\\s(\\*|\\d{1,2})(/\\d+)?){4}$",
                message = "Invalid cron expression"
        )
        String cronExpression,
        @Size(max = 10, message = "Max 10 sessions allowed")
        List<SessionDto> sessions
) {
    public record SessionDto(
            @NotBlank(message = "Session name required")
            @Size(max = 50)
            String name,

            @NotBlank(message = "Session time required")
            @Pattern(regexp = "^([0-1]?[0-9]|2[0-3]):[0-5][0-9]$", message = "Session time must be HH:mm")
            String time
    ) {}
}
