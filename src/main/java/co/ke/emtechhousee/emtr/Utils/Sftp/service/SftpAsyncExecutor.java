package co.ke.emtechhousee.emtr.Utils.Sftp.service;

import co.ke.emtechhousee.emtr.Utils.Sftp.components.LocalPathValidator;
import co.ke.emtechhousee.emtr.Utils.Sftp.components.PathResolver;
import co.ke.emtechhousee.emtr.Utils.Sftp.strategy.SourceHandler;
import co.ke.emtechhousee.emtr.Utils.Sftp.strategy.SourceHandlerFactory;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;


@Slf4j
@Component
@RequiredArgsConstructor
public class SftpAsyncExecutor {

    private final SourceHandlerFactory handlerFactory;
    private final PathResolver pathResolver;
    private final LocalPathValidator localPathValidator;


    @Async("sftpTaskExecutor")
    public CompletableFuture<Map<String, Object>> executeFolder(SftpService.SftpJobSpec spec) {

        String remoteTemplate = normalizePath(spec.getRemotePathTemplate());
        String localTemplate  = normalizePath(spec.getLocalPathTemplate());

        try {
            SourceHandler handler = handlerFactory.getHandler("SFTP");

            Map<String, Object> result;

            if (pathResolver.hasPlaceholders(remoteTemplate)) {
                result = downloadWithPlaceholderPaths(
                        spec, handler, remoteTemplate, localTemplate);
            } else {
                result = downloadWithLegacyScan(
                        spec, handler, remoteTemplate, localTemplate);
            }

            return CompletableFuture.completedFuture(result);

        } catch (Exception e) {
            log.error("SFTP folder download failed", e);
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

        localPathValidator.ensurePath(localTemplate, resolvedLocal);

        log.info("Folder download [placeholder mode] remote=[{}] → local=[{}]",
                resolvedRemote, resolvedLocal);

        SourceLocation tmp = buildTempLocation(spec, resolvedRemote, resolvedLocal);

        boolean ok = handler.downloadFolder(tmp, resolvedRemote, resolvedLocal, null);
        if (!ok) {
            throw new RuntimeException("Folder download failed for remote path: " + resolvedRemote);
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



    private Map<String, Object> downloadWithLegacyScan(
            SftpService.SftpJobSpec spec, SourceHandler handler,
            String baseRemotePath, String baseLocalPath) throws Exception {

        Date date = spec.getDate();
        String fileDateFormat = spec.getFileDateFormat();

        if (fileDateFormat == null || fileDateFormat.isBlank()) {
            String msg = "No placeholders in path and no fileDateFormat configured — cannot locate folder";
            log.warn(msg);
        }

        assert fileDateFormat != null;
        String dateSuffix = new SimpleDateFormat(fileDateFormat).format(date);
        log.info("Legacy scan mode — looking for directories containing [{}] under [{}]",
                dateSuffix, baseRemotePath);

        SourceLocation tmp = buildTempLocation(spec, baseRemotePath, baseLocalPath);

        List<String> matches = handler.findMatchingDirectories(tmp, baseRemotePath, dateSuffix);

        if (matches.isEmpty()) {
            String msg = "No directory matching date [" + dateSuffix + "] found under: " + baseRemotePath;
            log.warn(msg);
        }

        log.info("Found {} matching directories: {}", matches.size(), matches);

        List<Map<String, String>> downloaded = new ArrayList<>();
        for (String dirName : matches) {
            String remoteFolder = baseRemotePath + "/" + dirName;
            String localFolder  = baseLocalPath  + "/" + dirName;

            if (new File(localFolder).exists()) {
                throw new DuplicateKeyException("Folder already exists locally: " + localFolder);
            }

            boolean ok = handler.downloadFolder(tmp, remoteFolder, localFolder, null);
            if (!ok) {
                throw new RuntimeException("Folder download failed: " + remoteFolder);
            }

            log.info("Downloaded folder: {} → {}", remoteFolder, localFolder);
            Map<String, String> entry = new HashMap<>();
            entry.put("remoteFolder", remoteFolder);
            entry.put("localFolder", localFolder);
            downloaded.add(entry);
        }

        return Map.of(
                "status", "COMPLETED",
                "downloadedFolders", downloaded,
                "count", downloaded.size(),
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

    private String normalizePath(String p) {
        if (p == null) return null;
        return p.replace("\\", "/").replaceAll("/+", "/");
    }

}
