package co.ke.emtechhousee.emtr.Utils.SFTP.service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.SFTP.handler.DownloadProgressTracker;
import co.ke.emtechhousee.emtr.Utils.SFTP.strategy.SourceHandler;
import co.ke.emtechhousee.emtr.Utils.SFTP.strategy.SourceHandlerFactory;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
@Slf4j
public class SftpService {

    private final SourceHandlerFactory handlerFactory;
    private final DownloadProgressTracker progressTracker;

    public void processSftpFiles(SourceLocation location, Date date) throws Exception {
        validateSourceType(location);
        validateSftpConfig(location);

        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);

        String fileName = buildExpectedFileName(fileConfig, date);
        SourceHandler handler = handlerFactory.getHandler("SFTP");

        try {
            handler.process(location, fileName);
        } catch (SftpException e) {
            throw new ResourceNotFoundException("File not found: " + fileName);
        }
        log.info("Downloaded file: {}", fileName);
    }

    @Async("sftpTaskExecutor")
    public CompletableFuture<Map<String, Object>> processSftpFolder(
            SourceLocation location, String dateStr, String sessionId) throws Exception {

        validateSourceType(location);
        validateSftpConfig(location);

        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);
        Date date = parseDate(dateStr);

        // Build folder paths
        String dateSuffix = new SimpleDateFormat(fileConfig.getFileDateFormat()).format(date);
        String remoteFolder = location.getRemotePath() + File.separator + dateSuffix;
        String localFolder = location.getLocalPath() + File.separator + dateSuffix;

        log.info("Remote: {}", remoteFolder);
        log.info("Local: {}", localFolder);

        if (location.getReconFileConfig() != null) {
            FileConfig currentFileConfig = location.getReconFileConfig();
            remoteFolder = location.getRemotePath() + File.separator +
                    currentFileConfig.getFileName() + "_" + dateSuffix;
            localFolder = location.getLocalPath() + File.separator +
                    currentFileConfig.getFileName() + "_" + dateSuffix;
        }

        // Check if folder exists
        File localDir = new File(localFolder);
        if (localDir.exists()) {
            throw new DuplicateKeyException("Folder already exists: " + localFolder);
        }

        // Start progress tracking
        progressTracker.startSession(sessionId, remoteFolder, localFolder);

        String finalRemoteFolder = remoteFolder;
        String finalLocalFolder = localFolder;
        return CompletableFuture.supplyAsync(() -> {
            try {
                SourceHandler handler = handlerFactory.getHandler("SFTP");
                boolean success = handler.downloadFolder(location, finalRemoteFolder, finalLocalFolder, sessionId);

                if (!success) {
                    throw new ResourceNotFoundException("Remote folder not found: " + finalRemoteFolder);
                }

                log.info("Downloaded folder: {} → {}", finalRemoteFolder, finalLocalFolder);

                Map<String, Object> result = new HashMap<>();
                result.put("status", "COMPLETED");
                result.put("sessionId", sessionId);
                result.put("localFolder", finalLocalFolder);
                result.put("remoteFolder", finalRemoteFolder);
                result.put("message", "Folder download completed successfully");
                result.put("timestamp", new Date());

                progressTracker.completeSession(sessionId);
                return result;

            } catch (Exception e) {
                log.error("Async download failed for session: {}", sessionId, e);
                progressTracker.failSession(sessionId, e.getMessage());

                Map<String, Object> errorResult = new HashMap<>();
                errorResult.put("status", "FAILED");
                errorResult.put("sessionId", sessionId);
                errorResult.put("error", e.getMessage());
                errorResult.put("timestamp", new Date());

                return errorResult;
            }
        });
    }

    public void processSftpFolderSync(SourceLocation location, String dateStr) throws Exception {
        String sessionId = "sync-" + System.currentTimeMillis();
        CompletableFuture<Map<String, Object>> future = processSftpFolder(location, dateStr, sessionId);

        Map<String, Object> result = future.get();

        if ("FAILED".equals(result.get("status"))) {
            throw new RuntimeException("Download failed: " + result.get("error"));
        }
    }

    public Map<String, Object> getDownloadStatus(String sessionId) {
        DownloadProgressTracker.SessionProgress progress =
                progressTracker.getSessionProgress(sessionId);

        if (progress == null) {
            Map<String, Object> notFound = new HashMap<>();
            notFound.put("status", "NOT_FOUND");
            notFound.put("message", "Session not found");
            return notFound;
        }

        Map<String, Object> status = new HashMap<>();
        status.put("sessionId", progress.getSessionId());
        status.put("status", progress.getStatus());
        status.put("overallProgress", Math.round(progress.getOverallProgress() * 100.0) / 100.0);
        status.put("currentFile", progress.getCurrentFile());
        status.put("currentFileProgress", Math.round(progress.getCurrentFileProgress() * 100.0) / 100.0);
        status.put("completedFiles", progress.getCompletedFiles());
        status.put("totalFiles", progress.getTotalFiles());
        status.put("localPath", progress.getLocalPath());
        status.put("remotePath", progress.getRemotePath());
        status.put("elapsedTime", progress.getElapsedTime());
        status.put("startTime", new Date(progress.getStartTime()));

        if (progress.getEndTime() != null) {
            status.put("endTime", new Date(progress.getEndTime()));
        }

        if (progress.getErrorMessage() != null) {
            status.put("error", progress.getErrorMessage());
        }

        return status;
    }

    public void cancelDownload(String sessionId) {
        DownloadProgressTracker.SessionProgress progress =
                progressTracker.getSessionProgress(sessionId);

        if (progress != null && !progress.getStatus().equals("COMPLETED")
                && !progress.getStatus().equals("FAILED")) {
            progressTracker.failSession(sessionId, "Download cancelled by user");
        }
    }

    private void validateSourceType(SourceLocation location) {
        if (location.getSourceType() != SourceType.SFTP) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Expected SFTP", "INVALID_SOURCE_TYPE");
        }
    }

    private void validateSftpConfig(SourceLocation src) {
        if (src.getHostname() == null || src.getUsername() == null ||
                src.getRemotePath() == null || src.getLocalPath() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Missing SFTP config", "INVALID_SFTP_CONFIG");
        }
    }

    private void validateFileConfig(FileConfig config) {
        if (config == null || config.getFileName() == null || config.getFileName().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File config disabled", "FILE_CONFIG_DISABLED");
        }
    }

    private String buildExpectedFileName(FileConfig config, Date date) {
        String ext = config.getFileExtension();
        if (!ext.startsWith(".")) ext = "." + ext;

        if (config.getFileDateFormat() != null && !config.getFileDateFormat().isEmpty()) {
            return config.getFileName() +
                    new SimpleDateFormat(config.getFileDateFormat()).format(date).toUpperCase(Locale.ENGLISH) + ext;
        }
        return config.getFileName() + ext;
    }

    private Date parseDate(String dateStr) throws Exception {
        if (dateStr == null || dateStr.isEmpty()) return null;
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);
        return sdf.parse(dateStr);
    }

    public Map<String, Object> testSftpConnection(SourceLocation location) {
        Map<String, Object> result = new HashMap<>();
        Session session = null;

        try {
            validateSourceType(location);
            validateSftpConfig(location);

            log.info("Testing SFTP connection to {}:{}",
                    location.getHostname(), location.getPort());

            JSch jsch = new JSch();

            String host = location.getHostname();
            int port = location.getPort() != null ? location.getPort() : 22;
            String username = location.getUsername();
            String password = location.getPassword();

            session = jsch.getSession(username, host, port);
            session.setPassword(password);

            session.setConfig("StrictHostKeyChecking", "no");
            session.setTimeout(5000);
            session.connect();

            if (session.isConnected()) {
                boolean canAccessPath = testRemotePathAccess(session, location.getRemotePath());

                result.put("status", "SUCCESS");
                result.put("message", "SFTP connection established successfully");
                result.put("hostname", host);
                result.put("port", port);
                result.put("username", username);
                result.put("remotePathAccessible", canAccessPath);
                result.put("timestamp", new Date());

                if (canAccessPath) {
                    result.put("pathMessage", "Remote path is accessible: " + location.getRemotePath());
                } else {
                    result.put("pathMessage", "Connected but remote path may not exist: " + location.getRemotePath());
                }
            } else {
                throw new JSchException("Connection failed - session not connected");
            }

        } catch (ApiException e) {
            log.error("SFTP connection validation failed: {}", e.getMessage());
            result.put("status", "FAILED");
            result.put("error", e.getMessage());
            result.put("errorCode", e.getErrorCode());
            result.put("timestamp", new Date());

        } catch (JSchException e) {
            log.error("SFTP connection failed: {}", e.getMessage());
            result.put("status", "FAILED");
            result.put("error", extractConnectionError(e));
            result.put("errorType", "CONNECTION_ERROR");
            result.put("timestamp", new Date());

        } catch (Exception e) {
            log.error("Unexpected error testing SFTP connection: {}", e.getMessage());
            result.put("status", "FAILED");
            result.put("error", e.getMessage());
            result.put("errorType", "UNEXPECTED_ERROR");
            result.put("timestamp", new Date());

        } finally {
            if (session != null && session.isConnected()) {
                session.disconnect();
                log.debug("Test session disconnected");
            }
        }

        return result;
    }

    private boolean testRemotePathAccess(Session session, String remotePath) {
        com.jcraft.jsch.ChannelSftp channelSftp = null;
        try {
            channelSftp = (com.jcraft.jsch.ChannelSftp) session.openChannel("sftp");
            channelSftp.connect(3000);

            if (remotePath != null && !remotePath.trim().isEmpty()) {
                try {
                    channelSftp.cd(remotePath);
                    return true;
                } catch (com.jcraft.jsch.SftpException e) {
                    log.warn("Remote path may not exist or accessible: {}", remotePath);
                    return false;
                }
            }
            return true;

        } catch (Exception e) {
            log.warn("Could not test remote path access: {}", e.getMessage());
            return false;
        } finally {
            if (channelSftp != null && channelSftp.isConnected()) {
                channelSftp.disconnect();
            }
        }
    }


    private String extractConnectionError(JSchException e) {
        String message = e.getMessage();

        if (message == null) {
            return "Unknown connection error";
        }

        if (message.contains("Auth fail") || message.contains("authentication failure")) {
            return "Authentication failed - Invalid username or password";
        } else if (message.contains("Connection refused")) {
            return "Connection refused - Check hostname and port";
        } else if (message.contains("UnknownHostException")) {
            return "Unknown host - Check hostname";
        } else if (message.contains("timeout")) {
            return "Connection timeout - Server not responding";
        } else if (message.contains("network is unreachable")) {
            return "Network unreachable - Check network connectivity";
        } else if (message.contains("invalid privatekey")) {
            return "Invalid SSH key (if using key authentication)";
        } else {
            return message;
        }
    }
}