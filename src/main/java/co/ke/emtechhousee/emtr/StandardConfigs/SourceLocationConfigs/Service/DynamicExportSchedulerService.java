package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
public class DynamicExportSchedulerService {
    


    private final SourceLocationRepository sourceLocationRepository;
    private final DatabaseTransactionExportService databaseService;
    private final ApiTransactionExportService apiService;
    private final TaskScheduler taskScheduler;

    private Map<Long, ScheduledFuture<?>> scheduledTasks = new ConcurrentHashMap<>();  // Track active schedules

    // @EventListener(ContextRefreshedEvent.class)
    // public void initializeSchedules() {
    //     refreshAllSchedules();
    // }

    
    @Scheduled(fixedRate = 60000)  // Every 1 minute
    public void periodicRefresh() {
        refreshAllSchedules();
    }

    public void refreshAllSchedules() {
        log.info("Refreshing all dynamic schedules");

        // Cancel existing
        scheduledTasks.values().forEach(future -> future.cancel(false));
        scheduledTasks.clear();

        List<SourceLocation> schedulableSources = sourceLocationRepository.findBySourceTypeInAndStatus(
                List.of(SourceType.DATABASE, SourceType.API), true);

        for (SourceLocation source : schedulableSources) {
            if (source.getScheduleCron() == null || source.getScheduleCron().trim().isEmpty()) {
                continue;
            }

            try {
                Runnable task = () -> {
                    String currentDate = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
                    log.info("Scheduled export for source ID: {} with date: {}", source.getId(), currentDate);
                    try {
                        if (SourceType.DATABASE.equals(source.getSourceType())) {
                            databaseService.processAndExportDatabaseTransactions(source.getId(), currentDate);
                        } else if (SourceType.API.equals(source.getSourceType())) {
                            apiService.processAndExportApiTransactions(source.getId(), currentDate);
                        }
                    } catch (Exception e) {
                        log.error("Scheduled export failed for source ID: {}: {}", source.getId(), e.getMessage(), e);
                    }
                };

                ScheduledFuture<?> future = taskScheduler.schedule(task, new CronTrigger(source.getScheduleCron()));
                scheduledTasks.put(source.getId(), future);
                log.info("Scheduled export for source ID: {} with cron: {}", source.getId(), source.getScheduleCron());
            } catch (Exception e) {
                log.error("Failed to schedule source ID: {} with cron: {}: {}", 
                          source.getId(), source.getScheduleCron(), e.getMessage());
            }
        }
    }
}