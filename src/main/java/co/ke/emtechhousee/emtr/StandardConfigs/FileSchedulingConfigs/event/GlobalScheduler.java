package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.event;

import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.service.ScheduleConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

@Component
@RequiredArgsConstructor
@Slf4j
public class GlobalScheduler {
    private final ScheduleConfigService scheduleConfigService;
    private final TaskScheduler taskScheduler;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final ConcurrentHashMap<Long, List<ScheduledFuture<?>>> jobs = new ConcurrentHashMap<>();

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        log.info("Loading all enabled schedules...");
        scheduleConfigService.findAllEnabledWithSourceLocation().forEach(this::schedule);
    }
    @EventListener
    public void onScheduleChange(ScheduleChangedEvent event) {
        ScheduleConfig config = event.getConfig();
        cancel(config.getId());
        if (config.isEnabled()) {
            schedule(config);
        }
    }

    private void schedule(ScheduleConfig config) {
        if (config.getCronExpression() != null && !config.getCronExpression().trim().isEmpty()) {
            scheduleWithCron(config);
        } else {
            switch (config.getPullMode()) {
                case DAILY -> scheduleDaily(config);
                case SESSION -> scheduleSessions(config);
                case HYBRID -> {
                    if (config.getDailyPullTime() != null && !config.getDailyPullTime().trim().isEmpty()) {
                        scheduleDaily(config);
                    }
                    if (config.getSessions() != null && !config.getSessions().isEmpty()) {
                        scheduleSessions(config);
                    }
                }
            }
        }
    }

    private void scheduleWithCron(ScheduleConfig config) {
        trigger(config.getCronExpression().trim(), config);
    }

    private void scheduleDaily(ScheduleConfig config) {
        String time = config.getDailyPullTime() != null ? config.getDailyPullTime().trim() : "08:00";
        trigger(toCron(time), config);
    }

    private void scheduleSessions(ScheduleConfig config) {
        config.getSessions().forEach(session -> {
            trigger(toCron(session.getTime()), config, session.getName());
        });
    }

    private void trigger(String cron, ScheduleConfig config, String... sessionNames) {
        Runnable task = () -> {
            log.info("TRIGGER → handlerKey: {} | cron: {} | session: {}",
                    config.getHandlerKey(), cron, sessionNames.length > 0 ? sessionNames[0] : "none");
            applicationEventPublisher.publishEvent(new PullTriggerEvent(config, sessionNames));
        };

        ScheduledFuture<?> job = taskScheduler.schedule(task, new CronTrigger(cron));
        jobs.computeIfAbsent(config.getId(), k -> new ArrayList<>()).add(job);
    }

    private void cancel(Long configId) {
        List<ScheduledFuture<?>> oldJobs = jobs.getOrDefault(configId, List.of());
        oldJobs.forEach(job -> job.cancel(false));
        jobs.put(configId, new ArrayList<>());
    }

    private String toCron(String time) {
        String[] parts = time.split(":");
        return String.format("0 %s %s * * *", parts[1], parts[0]);
    }
}
