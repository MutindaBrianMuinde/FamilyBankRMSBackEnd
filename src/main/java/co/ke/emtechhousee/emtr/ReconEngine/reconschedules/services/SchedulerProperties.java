package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.ZoneId;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "scheduler")
public class SchedulerProperties {

    private String timezone;

    public ZoneId zone() {
        if (timezone == null || timezone.isBlank()) {
            throw new IllegalStateException("scheduler.timezone must be configured");
        }
        return ZoneId.of(timezone);
    }
}