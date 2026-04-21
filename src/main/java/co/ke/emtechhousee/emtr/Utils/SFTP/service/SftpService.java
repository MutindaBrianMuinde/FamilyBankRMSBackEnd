package co.ke.emtechhousee.emtr.Utils.SFTP.service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.SFTP.handler.ConnectionTestResponse;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
@Slf4j
public class SftpService {

    private final SourceHandlerFactory handlerFactory;
    private final DownloadProgressTracker progressTracker;
    @Value("${secret.key}")
    private  String secretHashKey;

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


    @lombok.Builder
    @lombok.Value
    public static class SftpJobSpec {
        String hostname;
        int port;
        String username;
        String password;
        String remotePath;
        String localPath;
        String fileDateFormat;
    }

    public SftpJobSpec buildJobSpec(SourceLocation location) {
        validateSourceType(location);
        validateSftpConfig(location);
        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);

        return SftpJobSpec.builder()
                .hostname(location.getHostname())
                .port(location.getPort())
                .username(location.getUsername())
                .password(safeDecrypt(location.getPassword()))
                .remotePath(location.getRemotePath())
                .localPath(location.getLocalPath())
                .fileDateFormat(fileConfig.getFileDateFormat())
                .build();
    }


    public CompletableFuture<Map<String, Object>> processSftpFolder(
            SourceLocation location, String dateStr, String sessionId) throws Exception {
        SftpJobSpec spec = buildJobSpec(location);
        return processSftpFolder(spec, dateStr, sessionId);
    }

    @Async("sftpTaskExecutor")
    public CompletableFuture<Map<String, Object>> processSftpFolder(
            SftpJobSpec spec, String dateStr, String sessionId) {

        Date date = null;
        try {
            date = parseDate(dateStr);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        String dateSuffix = new SimpleDateFormat(spec.getFileDateFormat()).format(date);

        String baseRemotePath = normalizePath(spec.getRemotePath());
        String baseLocalPath = normalizePath(spec.getLocalPath());

        log.info("Base Remote Path: {}", baseRemotePath);
        log.info("Base Local Path: {}", baseLocalPath);
        log.info("Searching for directories containing date suffix: {}", dateSuffix);


        progressTracker.startSession(sessionId, baseRemotePath, baseLocalPath);

        return CompletableFuture.supplyAsync(() -> {
            try {
                SourceLocation tmp = SourceLocation.builder()
                        .sourceType(SourceType.SFTP)
                        .hostname(spec.getHostname())
                        .port(spec.getPort())
                        .username(spec.getUsername())
                        .password(spec.getPassword())
                        .remotePath(baseRemotePath)
                        .localPath(baseLocalPath)
                        .build();

                SourceHandler handler = handlerFactory.getHandler("SFTP");
                List<String> matches = handler.findMatchingDirectories(tmp, baseRemotePath, dateSuffix);

                if (matches.isEmpty()) {
                    String msg = "Target folder does not exist in the path";
                    log.warn("{}: {} (dateSuffix={})", msg, baseRemotePath, dateSuffix);
                    progressTracker.failSession(sessionId, msg);
                    return responseFailed(sessionId, msg);
                }

                log.info("Found {} matching directories: {}", matches.size(), matches);

                List<Map<String, String>> downloaded = new ArrayList<>();
                for (String dirName : matches) {
                    String remoteFolder = baseRemotePath + File.separator + dirName;
                    String localFolder = baseLocalPath + File.separator + dirName;

                    File targetLocal = new File(localFolder);
                    if (targetLocal.exists()) {
                        throw new DuplicateKeyException("Folder already exists: " + localFolder);
                    }

                    boolean ok = handler.downloadFolder(tmp, remoteFolder, localFolder, sessionId);
                    if (!ok) {
                        throw new RuntimeException("Folder download failed: " + remoteFolder);
                    }

                    log.info("Downloaded folder: {} → {}", remoteFolder, localFolder);
                    Map<String, String> entry = new HashMap<>();
                    entry.put("remoteFolder", remoteFolder);
                    entry.put("localFolder", localFolder);
                    downloaded.add(entry);
                }

                Map<String, Object> result = new HashMap<>();
                result.put("status", "COMPLETED");
                result.put("sessionId", sessionId);
                result.put("downloadedFolders", downloaded);
                result.put("count", downloaded.size());
                result.put("message", "Folder download completed successfully");
                result.put("timestamp", new Date());

                progressTracker.completeSession(sessionId);
                return result;

            } catch (Exception e) {
                log.error("Async download failed for session: {}", sessionId, e);
                String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                progressTracker.failSession(sessionId, message);
                return responseFailed(sessionId, message);
            }
        });
    }

    private Map<String, Object> responseFailed(String sessionId, String msg) {
        Map<String, Object> errorResult = new HashMap<>();
        errorResult.put("status", "FAILED");
        errorResult.put("sessionId", sessionId);
        errorResult.put("error", msg);
        errorResult.put("timestamp", new Date());
        return errorResult;
    }

    private String normalizePath(String p) {
        if (p == null) return null;
        return p.replace("\\", "/").replaceAll("/+", "/");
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

    public ConnectionTestResponse testSftpConnection(SourceLocation location) {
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
            String remotePath = location.getRemotePath();

            session = jsch.getSession(username, host, port);
            session.setPassword(password);

            session.setConfig("StrictHostKeyChecking", "no");
            session.setTimeout(5000);
            session.connect();

            if (session.isConnected()) {
                boolean canAccessPath = testRemotePathAccess(session, remotePath);

                return ConnectionTestResponse.success(
                        host,
                        port,
                        username,
                        canAccessPath,
                        remotePath != null ? remotePath : "/"
                );
            } else {
                throw new JSchException("Connection failed - session not connected");
            }

        } catch (ApiException e) {
            log.error("SFTP connection validation failed: {}", e.getMessage());
            return ConnectionTestResponse.failure(
                    e.getMessage(),
                    "VALIDATION_ERROR",
                    e.getErrorCode()
            );

        } catch (JSchException e) {
            log.error("SFTP connection failed: {}", e.getMessage());
            return ConnectionTestResponse.failure(
                    extractConnectionError(e),
                    "CONNECTION_ERROR"
            );

        } catch (Exception e) {
            log.error("Unexpected error testing SFTP connection: {}", e.getMessage());
            return ConnectionTestResponse.failure(
                    "Unexpected error: " + e.getMessage(),
                    "UNEXPECTED_ERROR"
            );

        } finally {
            if (session != null && session.isConnected()) {
                session.disconnect();
                log.debug("Test session disconnected");
            }
        }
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

    public String safeDecrypt(String value)   {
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