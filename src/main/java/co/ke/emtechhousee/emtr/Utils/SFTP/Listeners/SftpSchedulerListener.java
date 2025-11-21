package co.ke.emtechhousee.emtr.Utils.SFTP.Listeners;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.event.PullTriggerEvent;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.Utils.SFTP.Service.SftpService;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SftpFolderDownloadRequest;
import co.ke.emtechhousee.emtr.exceptions.custom.MaximumRetriesException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Component
@RequiredArgsConstructor
@Slf4j
public class SftpSchedulerListener {

    private final SftpService sftpService;

    @EventListener
    @Async
    public void onPullTrigger(PullTriggerEvent pullTriggerEvent) throws Exception {
        ScheduleConfig config = pullTriggerEvent.config();
        String handlerKey = config.getHandlerKey();

        if (!handlerKey.toLowerCase().contains("sftp")) {
            return;
        }

        String[] sessions = pullTriggerEvent.sessionNames();
        String sessionName = sessions.length > 0 ? sessions[0] : null;

        log.info("SFTP Pull starting for handlerkey ; {}, session :{}", handlerKey, sessionName);

        try {
            if(config.getTargetType() == ScheduleConfig.TargetType.FILE){
                retryFilePull(config, sessionName);
            } else {
                retryFolderPull(config, sessionName);
            }
        } catch (Exception e) {
            log.error("SFTP Pull failed", e);
            throw new MaximumRetriesException();
        }
    }

    @Retryable(
            value = { Exception.class},
            maxAttempts = 3,
            backoff = @Backoff(delay = 5000, multiplier = 2)
    )
    private void retryFilePull(ScheduleConfig config, String sessionName) throws Exception {
        SourceLocation location = config.getSourceLocation();
        LocalDate date = getDateForSession(config, sessionName);
        String fileType = String.valueOf(location.getReconFileConfig().getFileType());
        sftpService.processSftpFiles(location, java.sql.Date.valueOf(date), fileType);
        log.info("FILE PULL SUCCESS → {}", config.getHandlerKey());
    }

    @Retryable(value = { Exception.class },
            maxAttempts = 3,
            backoff = @Backoff(delay = 10000, multiplier = 1.5)
    )
    private void retryFolderPull(ScheduleConfig config, String sessionName) throws Exception {
        SourceLocation location = config.getSourceLocation();
        FileConfig fileConfig = location.getReconFileConfig();
        LocalDate today = LocalDate.now();

        String formattedDate = today.format(DateTimeFormatter.ofPattern(fileConfig.getFileDateFormat()));

        String folderName = formattedDate;
        if (sessionName != null && !sessionName.trim().isEmpty()) {
            folderName += "_" + sessionName.trim();
        }

        SftpFolderDownloadRequest request = SftpFolderDownloadRequest.builder()
                .sourceLocationId(location.getId())
                .dateStr(today.format(DateTimeFormatter.ISO_LOCAL_DATE))
                .fileType(String.valueOf(fileConfig.getFileType()))
                .predefinedFolder(folderName)
                .build();

        sftpService.processSftpFolder(location, request);
    }

    private LocalDate getDateForSession(ScheduleConfig config, String sessionName) {
        return LocalDate.now();
    }

    @Recover
    private void recoverFilePull(Exception e, ScheduleConfig config, String sessionName) {
        log.error("FILE PULL FAILED AFTER 3 RETRIES → handlerKey: {}", config.getHandlerKey(), e);
        // TODO: throw alert for manual intervention
    }

    @Recover
    private void recoverFolderPull(Exception e, ScheduleConfig config, String sessionName) {
        log.error("FOLDER PULL FAILED AFTER 3 RETRIES → handlerKey: {}", config.getHandlerKey(), e);
        // TODO: Alert for manual intervention
    }

}