package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.SchedulerConfigRepository;

import co.ke.emtechhousee.emtr.Utils.SFTP.service.SftpService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;
import java.util.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
public class DynamicExportSchedulerService {
    private final SchedulerConfigRepository schedulerConfigRepository;
    private final DatabaseTransactionExportService databaseService;
    private final ApiTransactionExportService apiService;
    private final SftpService sftpService;
    private final TaskScheduler taskScheduler;

    private final Map<Long, ScheduledFuture<?>> scheduledTasks = new ConcurrentHashMap<>();
    private final ReentrantLock refreshLock = new ReentrantLock();
    private volatile boolean initialRefreshDone = false;

    @EventListener(ContextRefreshedEvent.class)
    public void initializeSchedules() {
        refreshAllSchedules();
        initialRefreshDone = true;
    }

    @Scheduled(fixedRate = 300000)  // Every 5 minutes
    public void periodicRefresh() {
        if (!initialRefreshDone) {
            return;
        }
        refreshAllSchedules();
    }

    public void refreshAllSchedules() {
        if (refreshLock.tryLock()) {
            try {
                log.info("Refreshing all dynamic schedules");
                // Cancel existing tasks
                scheduledTasks.values().forEach(future -> future.cancel(false));
                scheduledTasks.clear();

                // Fetch enabled scheduler configs
                List<SchedulerConfig> configs = schedulerConfigRepository.findByEnabled(true);

                for (SchedulerConfig config : configs) {
                    SourceLocation source = config.getSourceLocation();
                    // Validate type match
                    if (!config.getScheduleType().name().equals(source.getSourceType().name())) {
                        log.warn("Skipping mismatched schedule type for source ID: {} (config type: {}, source type: {})",
                                source.getId(), config.getScheduleType(), source.getSourceType());
                        continue;
                    }

                    String cron = config.getCronExpression();
                    try {
                        Runnable task = () -> {
                            String currentDate = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
                            Date sftpDate = Date.from(LocalDate.parse(currentDate).atStartOfDay(ZoneId.systemDefault()).toInstant());
                            log.info("Scheduled export for source ID: {} (config ID: {}) with date: {}", source.getId(), config.getId(), currentDate);
                            try {
                                switch (source.getSourceType()) {
                                    case DATABASE -> databaseService.processAndExportDatabaseTransactions(source.getId(), currentDate);
                                    case API -> apiService.processAndExportApiTransactions(source.getId(), currentDate);
                                    case SFTP -> {
                                            if (source.getTargetType() == SourceLocation.TargetType.FOLDER) {
                                                sftpService.processSftpFolderSync(source, currentDate);
                                            } else {
                                                sftpService.processSftpFiles(source, sftpDate);
                                            }
                                        }
                                    default -> log.warn("Unsupported source type: {}", source.getSourceType());
                                }
                            } catch (Exception e) {
                                log.error("Scheduled export failed for source ID: {} (config ID: {}): {}", source.getId(), config.getId(), e.getMessage(), e);
                            }
                        };

                        ScheduledFuture<?> future = taskScheduler.schedule(task, new CronTrigger(cron));
                        scheduledTasks.put(config.getId(), future);  // Key by config ID (allows multiple per source)
                        log.info("Scheduled export for source ID: {} (config ID: {}) with cron: {}", source.getId(), config.getId(), cron);
                    } catch (Exception e) {
                        log.error("Failed to schedule config ID: {} for source ID: {} with cron: {}: {}", config.getId(), source.getId(), cron, e.getMessage());
                    }
                }
            } finally {
                refreshLock.unlock();
            }
        } else {
            log.debug("Refresh already in progress; skipping");
        }
    }
}