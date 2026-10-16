package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.repository.SchedulerConfigRepository;
import co.ke.emtechhousee.emtr.Utils.Sftp.service.SftpService;
import co.ke.emtechhousee.emtr.Utils.mailutil.MailService;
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
import java.time.ZoneId;

import static org.apache.commons.lang3.StringUtils.isNumeric;


@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
public class DynamicExportSchedulerService {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final SchedulerConfigRepository schedulerConfigRepository;
    private final DatabaseTransactionExportService databaseService;
    private final ApiTransactionExportService apiService;
    private final SftpService sftpService;
    private final TaskScheduler taskScheduler;
    private final MailService mailService;
    private final SourceLocationService sourceLocationService;

    private final Map<Long, ScheduledFuture<?>> scheduledTasks = new ConcurrentHashMap<>();
    private final ReentrantLock refreshLock = new ReentrantLock();
    private volatile boolean initialRefreshDone = false;

    @EventListener(ContextRefreshedEvent.class)
    public void initializeSchedules() {
        refreshAllSchedules();
        initialRefreshDone = true;
    }

    @Scheduled(fixedRate = 60000)
    public void periodicRefresh() {
        if (!initialRefreshDone) {
            return;
        }
        refreshAllSchedules();
    }

    public void refreshAllSchedules() {
        if (refreshLock.tryLock()) {
            try {
                scheduledTasks.values().forEach(future -> future.cancel(false));
                scheduledTasks.clear();

                List<SchedulerConfig> configs = schedulerConfigRepository.findByEnabled(true);

                for (SchedulerConfig config : configs) {
                    SourceLocation source = config.getSourceLocation();

                    if (!config.getScheduleType().name().equals(source.getSourceType().name())) {
                        log.warn("Skipping mismatched schedule type for source ID: {} (config type: {}, source type: {})",
                                source.getId(), config.getScheduleType(), source.getSourceType());
                        continue;
                    }

                    final Long sourceId = source.getId();
                    final Long configId = config.getId();
                    final String cron = config.getCronExpression();

                    try {
                        Runnable task = buildExportTask(sourceId, configId, cron);

                        ScheduledFuture<?> future = taskScheduler.schedule(task, new CronTrigger(cron));
                        scheduledTasks.put(configId, future);
                        /*log.info("Scheduled export for source ID: {} (config ID: {}) with cron: {}",
                                sourceId, configId, cron);*/

                    } catch (Exception e) {
                        log.error("Failed to schedule config ID: {} for source ID: {} with cron: {}: {}",
                                configId, sourceId, cron, e.getMessage());
                    }
                }
            } finally {
                refreshLock.unlock();
            }
        } else {
            log.debug("Refresh already in progress; skipping");
        }
    }

    /**
     * Builds the runnable export task for a given source/config. The export date is
     * resolved from the freshly-loaded SourceLocation's dateOffsetDays, NOT from
     * LocalDate.now() directly - the source is loaded first, then the offset is applied.
     */
    private Runnable buildExportTask(Long sourceId, Long configId, String cron) {
        return () -> {
            SourceLocation freshSource = sourceLocationService.loadWithFileConfig(sourceId);

            LocalDate targetLocalDate = resolveTargetDate(freshSource);
            String targetDateStr = targetLocalDate.format(DATE_FORMATTER);
            Date targetDate = Date.from(targetLocalDate.atStartOfDay(ZoneId.systemDefault()).toInstant());

            log.info("Scheduled export for source ID: {} (config ID: {}) resolved date: {} (offsetDays: {})",
                    sourceId, configId, targetDateStr, freshSource.getDateOffsetDays());

            try {
                switch (freshSource.getSourceType()) {
                    case DATABASE ->
                            databaseService.processAndExportDatabaseTransactions(
                                    freshSource.getId(), targetDateStr);

                    case API ->
                            apiService.processAndExportApiTransactions(
                                    freshSource.getId(), targetDateStr);

                    case SFTP -> {
                        String jobId = UUID.randomUUID().toString();

//
//                        if (freshSource.getTargetType() == SourceLocation.TargetType.FOLDER) {
//                            sftpService.processSftpFolderAsync(freshSource, targetDateStr, jobId, true);
//                        } else {
//                            sftpService.processSftpFiles(freshSource, targetDate, true, jobId);
//                        }

                        log.warn("remote path {}",freshSource.getRemotePath());
                        if (isFolderDownload(freshSource)) {

                            sftpService.processSftpFolderAsync(freshSource, targetDateStr, jobId, true);
                        } else {
                            sftpService.processSftpFiles(freshSource, targetDate, true, jobId);
                        }
                    }

                    case EMAIL -> {
                        log.warn("from scheduler from emails {}", freshSource.getFromEmails());
                        mailService.readInboxAndDownloadAttachments(
                                cronToSeconds(cron),
                                freshSource.getFromEmails(),
                                freshSource.getFileNames(),
                                freshSource.getLocalPath(),
                                freshSource.getUsername(),
                                sftpService.safeDecrypt(freshSource.getPassword()),
                                freshSource.getHostname(),
                                freshSource.getPort().toString()
                        );
                    }

                    default -> log.warn("Unsupported source type: {}", freshSource.getSourceType());
                }
            } catch (Exception e) {
                log.error("Scheduled export failed for source ID: {} (config ID: {}): {}",
                        sourceId, configId, e.getMessage(), e);
            }
        };
    }

    /**
     * Resolves the date to use for this export run: LocalDate.now() minus the
     * source's configured dateOffsetDays (defaults to 0, i.e. today, when unset/null).
     */    
    private LocalDate resolveTargetDate(SourceLocation source) {
        Integer offset = source.getDateOffsetDays();
        int offsetDays = (offset != null) ? Math.abs(offset) : 0;
        return LocalDate.now().minusDays(offsetDays);
    }

    private int cronToSeconds(String cron) {
        final String[] parts = cron.trim().split("\\s+");

        if (parts.length != 6) {
            throw new IllegalArgumentException("Invalid cron expression: " + cron);
        }

        final String secondsPart = parts[0];
        final String minutesPart = parts[1];
        final String hoursPart   = parts[2];

        if (secondsPart.length() > 2 && secondsPart.charAt(0) == '*' && secondsPart.charAt(1) == '/') {
            return Integer.parseInt(secondsPart.substring(2));
        }

        if (minutesPart.length() > 2 && minutesPart.charAt(0) == '*' && minutesPart.charAt(1) == '/') {
            return Integer.parseInt(minutesPart.substring(2)) * 60;
        }

        if (hoursPart.length() > 2 && hoursPart.charAt(0) == '*' && hoursPart.charAt(1) == '/') {
            return Integer.parseInt(hoursPart.substring(2)) * 3600;
        }

        if (secondsPart.equals("0") && minutesPart.equals("0") && isNumeric(hoursPart)) {
            return 86400;
        }

        throw new UnsupportedOperationException(
                "Cron expression cannot be converted to fixed seconds: " + cron
        );
    }

    private boolean isFolderDownload(SourceLocation sourceLocation) {
        if (sourceLocation == null) return false;
        if (sourceLocation.getTargetType() == SourceLocation.TargetType.FOLDER) return true;

        // Preserve the existing convention for older configs that inferred folder
        // downloads from a remote path ending in a placeholder token.
        if (sourceLocation.getRemotePath() == null) return false;
        String path = sourceLocation.getRemotePath().trim();
        while (path.endsWith("/") || path.endsWith("\\")) {
            path = path.substring(0, path.length() - 1);
        }
        return path.endsWith("}");
    }
}
