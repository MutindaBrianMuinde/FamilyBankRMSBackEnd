package co.ke.emtechhousee.emtr.Utils.Sftp.service;

import co.ke.emtechhousee.emtr.Utils.Sftp.components.LocalPathValidator;
import co.ke.emtechhousee.emtr.Utils.Sftp.components.PathResolver;
import co.ke.emtechhousee.emtr.Utils.Sftp.strategy.SourceHandler;
import co.ke.emtechhousee.emtr.Utils.Sftp.strategy.SourceHandlerFactory;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.*;
import java.util.concurrent.CompletableFuture;


@Slf4j
@Component
@RequiredArgsConstructor
public class SftpAsyncExecutor {

    private final SourceHandlerFactory handlerFactory;
    private final PathResolver pathResolver;
    private final LocalPathValidator localPathValidator;
    private final SftpAlertService alertService;


    @Async("sftpTaskExecutor")
    public CompletableFuture<Map<String, Object>> executeFolder(SftpService.SftpJobSpec spec) {

        String remoteTemplate = normalizePath(spec.getRemotePathTemplate());
        String localTemplate  = normalizePath(spec.getLocalPathTemplate());

        try {
            SourceHandler handler = handlerFactory.getHandler("SFTP");

            Map<String, Object> result;

            if (pathResolver.hasPlaceholders(remoteTemplate)) {
                result = downloadWithPlaceholderPaths(spec, handler, remoteTemplate, localTemplate);
            } else {
                result = downloadConfiguredFolder(spec, handler, remoteTemplate, localTemplate);
            }

            return CompletableFuture.completedFuture(result);

        } catch (Exception e) {
            log.error("SFTP folder download failed", e);
            if (spec.isCron()) {
                alertService.sendFailureAlert(spec.getCreatedByEmail(), spec.getUpdatedByEmail(),
                        spec.getRemotePathTemplate(), e.getMessage());
            }
            return CompletableFuture.failedFuture(e);
        }
    }


    private Map<String, Object> downloadWithPlaceholderPaths(
            SftpService.SftpJobSpec spec, SourceHandler handler,
            String remoteTemplate, String localTemplate) throws Exception {

        FileConfig fileConfig = spec.getFileConfig();
        Date date = spec.getDate();

        String resolvedRemote = normalizePath(pathResolver.resolve(remoteTemplate, date, fileConfig));
        String resolvedLocal  = normalizePath(pathResolver.resolve(localTemplate,  date, fileConfig));

        log.info("Folder download [placeholder mode] remote=[{}] → local=[{}]",
                resolvedRemote, resolvedLocal);

        SourceLocation tmp = buildTempLocation(spec, resolvedRemote, resolvedLocal);

        if (!handler.remotePathExists(tmp, resolvedRemote)) {
            throw new RuntimeException("Remote directory no longer exists: " + resolvedRemote);
        }

        localPathValidator.ensurePath(localTemplate, resolvedLocal);

        boolean ok = handler.downloadFolder(tmp, resolvedRemote, resolvedLocal, spec.getJobId());
        if (!ok) {
            silentDeleteIfEmptyDir(resolvedLocal);
            throw new ResourceValidationException("Folder download failed for remote path: " + resolvedRemote);
        }

        log.info("Downloaded folder: {} → {}", resolvedRemote, resolvedLocal);

        return Map.of(
                "status", "COMPLETED",
                "remoteFolder", resolvedRemote,
                "localFolder", resolvedLocal,
                "message", "Folder download completed successfully",
                "timestamp", new Date()
        );
    }


    private Map<String, Object> downloadConfiguredFolder(
            SftpService.SftpJobSpec spec, SourceHandler handler,
            String remoteFolder, String localFolder) throws Exception {

        log.info("Folder download [static path] remote=[{}] → local=[{}]",
                remoteFolder, localFolder);

        SourceLocation tmp = buildTempLocation(spec, remoteFolder, localFolder);
        if (!handler.remotePathExists(tmp, remoteFolder)) {
            throw new RuntimeException("Remote directory does not exist: " + remoteFolder);
        }

        boolean ok = handler.downloadFolder(tmp, remoteFolder, localFolder, spec.getJobId());
        if (!ok) {
            silentDeleteIfEmptyDir(localFolder);
            throw new ResourceValidationException("Folder download failed for remote path: " + remoteFolder);
        }

        log.info("Downloaded folder: {} → {}", remoteFolder, localFolder);
        Map<String, String> entry = new HashMap<>();
        entry.put("remoteFolder", remoteFolder);
        entry.put("localFolder", localFolder);

        return Map.of(
                "status", "COMPLETED",
                "downloadedFolders", List.of(entry),
                "count", 1,
                "message", "Folder download completed successfully",
                "timestamp", new Date()
        );
    }


    private SourceLocation buildTempLocation(SftpService.SftpJobSpec spec,
                                             String resolvedRemotePath,
                                             String resolvedLocalPath) {
        return SourceLocation.builder()
                .sourceType(SourceType.SFTP)
                .hostname(spec.getHostname())
                .port(spec.getPort())
                .username(spec.getUsername())
                .password(spec.getPassword())
                .remotePath(resolvedRemotePath)
                .localPath(resolvedLocalPath)
                .build();
    }


    private void silentDeleteIfEmptyDir(String path) {
        try {
            File dir = new File(path);
            if (dir.exists() && dir.isDirectory()) {
                String[] contents = dir.list();
                if (contents == null || contents.length == 0) {
                    dir.delete();
                    log.debug("Cleaned up empty local directory: {}", path);
                }
            }
        } catch (Exception ignore) { }
    }

    private String normalizePath(String p) {
        if (p == null) return null;
        return p.replace("\\", "/").replaceAll("/+", "/");
    }
}
