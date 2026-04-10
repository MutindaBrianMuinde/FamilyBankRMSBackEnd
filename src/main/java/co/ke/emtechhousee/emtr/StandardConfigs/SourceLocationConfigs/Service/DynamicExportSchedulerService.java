package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.repository.SchedulerConfigRepository;
import co.ke.emtechhousee.emtr.Utils.SFTP.service.SftpService;

import co.ke.emtechhousee.emtr.Utils.mailutil.MailService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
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
    private final SchedulerConfigRepository schedulerConfigRepository;
    //    private final SchedulerConfigService schedulerConfigService;
    private final DatabaseTransactionExportService databaseService;
    private final ApiTransactionExportService apiService;
    private final SftpService sftpService;
    private final TaskScheduler taskScheduler;
    private final MailService mailService;

    private final Map<Long, ScheduledFuture<?>> scheduledTasks = new ConcurrentHashMap<>();
    private final ReentrantLock refreshLock = new ReentrantLock();
    private volatile boolean initialRefreshDone = false;
    @Value("${secret.key}")
    private  String secretHashKey;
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
                                    case DATABASE ->
                                            databaseService.processAndExportDatabaseTransactions(source.getId(), currentDate);
                                    case API -> apiService.processAndExportApiTransactions(source.getId(), currentDate);
                                    case SFTP -> {
                                        if (source.getTargetType() == SourceLocation.TargetType.FOLDER) {
                                            sftpService.processSftpFolderSync(source, currentDate);
                                        } else {
                                            sftpService.processSftpFiles(source, sftpDate);
                                        }
                                    }
                                    case EMAIL ->{
                                        log.warn("from scheduler from emails {}", source.getFromEmails());
                                        mailService.readInboxAndDownloadAttachments(cronToSeconds(cron),
                                                source.getFromEmails(),source.getFileNames(),source.getLocalPath(),
                                                source.getUsername(),safeDecrypt(source.getPassword()),source.getHostname(),source.getPort().toString());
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

    private int cronToSeconds(String cron) {

        final String[] parts = cron.trim().split("\\s+");

        if (parts.length != 6) {
            throw new IllegalArgumentException("Invalid cron expression: " + cron);
        }

        final String secondsPart = parts[0];
        final String minutesPart = parts[1];
        final String hoursPart = parts[2];

        // Case 1: every N seconds → */30 * * * * *
        if (secondsPart.length() > 2 && secondsPart.charAt(0) == '*' && secondsPart.charAt(1) == '/') {
            return Integer.parseInt(secondsPart.substring(2));
        }

        // Case 2: every N minutes → 0 */2 * * * *
        if (minutesPart.length() > 2 && minutesPart.charAt(0) == '*' && minutesPart.charAt(1) == '/') {
            return Integer.parseInt(minutesPart.substring(2)) * 60;
        }

        // Case 3: every N hours → 0 0 */3 * * *
        if (hoursPart.length() > 2 && hoursPart.charAt(0) == '*' && hoursPart.charAt(1) == '/') {
            return Integer.parseInt(hoursPart.substring(2)) * 3600;
        }

        // Case 4: daily → 0 0 0 * * *
        if (secondsPart.equals("0") && minutesPart.equals("0") && isNumeric(hoursPart)) {
            return 86400;
        }

        throw new UnsupportedOperationException(
                "Cron expression cannot be converted to fixed seconds: " + cron
        );
    }

    private String safeDecrypt(String value)   {
        if (value == null || value.isBlank()) {
            return value;
        }
        String secretKey = secretHashKey;
        byte[] keyBytes = HexFormat.of().parseHex(secretKey);
        SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");

        Cipher cipher = null;
        try {
            cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        } catch (NoSuchAlgorithmException | NoSuchPaddingException e) {
            log.error("Encryption/Decryption failed", e);
//            throw new RuntimeException(e);
        }


        try {
            cipher.init(Cipher.DECRYPT_MODE, keySpec);
            byte[] decodedBytes = Base64.getDecoder().decode(value);
            return new String(cipher.doFinal(decodedBytes), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("Failed to decrypt value, returning as-is: {}", value);
            return value;
        }
    }

}