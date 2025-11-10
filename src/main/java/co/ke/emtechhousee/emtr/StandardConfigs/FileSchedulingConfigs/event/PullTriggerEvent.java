package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.event;

import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;

public record PullTriggerEvent(
        ScheduleConfig config,
        String [] sessionNames
) {
}
