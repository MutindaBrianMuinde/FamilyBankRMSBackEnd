package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.event;

import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class ScheduleChangedEvent extends ApplicationEvent {
    private final ScheduleConfig config;
    public ScheduleChangedEvent(ScheduleConfig config) {
        super(config);
        this.config = config;
    }
}
