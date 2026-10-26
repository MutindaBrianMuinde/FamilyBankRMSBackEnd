package co.ke.emtechhousee.emtr.Utils.Sftp.service;

import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Utils.Sftp.enums.ConflictPolicy;
import co.ke.emtechhousee.emtr.Utils.Sftp.handler.FileConflictException;
import co.ke.emtechhousee.emtr.Utils.Sftp.handler.FileConflictHandler;
import co.ke.emtechhousee.emtr.Utils.Sftp.handler.FileProgressTracker;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.Sftp.components.PathResolver;
import co.ke.emtechhousee.emtr.Utils.Sftp.handler.ConnectionTestResponse;
import co.ke.emtechhousee.emtr.Utils.Sftp.strategy.SourceHandler;
import co.ke.emtechhousee.emtr.Utils.Sftp.strategy.SourceHandlerFactory;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpException;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Cipher;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Pattern;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.beans.BeanUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class SftpService {

    private final SourceHandlerFactory handlerFactory;
    private final FileProgressTracker progressTracker;
    private final SftpAsyncExecutor asyncExecutor;
    private final PathResolver pathResolver;
    private final SftpAlertService alertService;
    private final UserRepository userRepository;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\{([^}]+)}");

    private static final String MISSING_STAGING_PATH_MSG =
        "staging_path is required when ModuleType.reconType = CLEARING";

    @Value("${secret.key}")
    private String secretHashKey;

    @Value("${sftp.ssh-key-path:}")
    private String configuredSshKeyPath;


    @Transactional
    public FileConflictHandler.Outcome processSftpFiles(SourceLocation location, Date date, boolean isCron, String jobId) throws Exception {
        return processSftpFiles(location, date, isCron, jobId, null);
    }

    @Transactional
    public FileConflictHandler.Outcome processSftpFiles(SourceLocation location, Date date,
                                                        boolean isCron, String jobId,
                                                        ConflictPolicy requestedPolicy) throws Exception {
        progressTracker.start(jobId);
        validateSourceType(location);
        validateSftpConfig(location);

        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);

        SourceLocation effectiveLocation = withEffectiveLocalPath(location);

        // Cron can never be asked a question, so it always gets a policy.
        // Manual calls pass what the user chose; null means "ask the user" (409).
        ConflictPolicy policy = isCron ? resolveCronPolicy(location) : requestedPolicy;

        progressTracker.update(jobId, "Validating configuration", 20);
        progressTracker.update(jobId, "Connecting and downloading", 50);

        SourceHandler handler = handlerFactory.getHandler("SFTP");
        FileConflictHandler.Outcome outcome;
        try {
            outcome = handler.process(effectiveLocation, fileConfig, date, jobId, policy);
        } catch (FileConflictException e) {
            progressTracker.fail(jobId, e.getMessage());
            throw e;
        } catch (ApiException e) {
            progressTracker.fail(jobId, e.getMessage());
            if (isCron) alertService.sendFailureAlert(location, e.getMessage());
            throw e;
        } catch (Exception e) {
            String reason = e instanceof SftpException ?
                    "Remote file not found. Check configured path and file name. Detail: " + e.getMessage() :
                    e.getMessage();
            progressTracker.fail(jobId, reason);
            if (isCron) alertService.sendFailureAlert(location, reason);
            throw new ResourceNotFoundException(reason);
        }

        progressTracker.complete(jobId, outcomeMessage(outcome));
        log.info("Single-file download finished for location id={} outcome={}", location.getId(), outcome);
        return outcome;
    }

    private ConflictPolicy resolveCronPolicy(SourceLocation location) {
        return ConflictPolicy.SKIP;
    }

    private String outcomeMessage(FileConflictHandler.Outcome outcome) {
        return switch (outcome) {
            case SKIPPED -> "File already exists - skipped";
            case REPLACED -> "Existing file replaced";
            case MERGED -> "Remote content appended to existing file";
            case BACKED_UP_AND_REPLACED -> "Existing file backed up and replaced";
            default -> "Single-file download complete";
        };
    }


    @lombok.Builder
    @lombok.Value
    public static class SftpJobSpec {
        String hostname;
        int port;
        String username;
        String password;
        String remotePathTemplate;
        String localPathTemplate;
        FileConfig fileConfig;
        Date date;
        String createdBy;
        String updatedBy;
        String createdByEmail;
        String updatedByEmail;
        boolean isCron;
        String jobId;
    }

    @Transactional(readOnly = true)
    public SftpJobSpec buildJobSpec(SourceLocation location, Date date, boolean isCron, String jobId) {
        validateSourceType(location);
        validateSftpConfig(location);

        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);

        SourceLocation effectiveLocation = withEffectiveLocalPath(location);

        return SftpJobSpec.builder()
                .hostname(effectiveLocation.getHostname())
                .port(effectiveLocation.getPort())
                .username(effectiveLocation.getUsername())
                .password(safeDecrypt(effectiveLocation.getPassword()))
                .remotePathTemplate(effectiveLocation.getRemotePath())
                .localPathTemplate(effectiveLocation.getLocalPath())   // ← already swapped when postRenameMoveEnabled
                .fileConfig(fileConfig)
                .date(date)
                .createdBy(effectiveLocation.getCreatedBy())
                .updatedBy(effectiveLocation.getUpdatedBy())
                .createdByEmail(effectiveLocation.getCreatedByEmail())
                .updatedByEmail(effectiveLocation.getUpdatedByEmail())
                .isCron(isCron)
                .jobId(jobId)
                .build();
    }


    @SneakyThrows
    @Transactional
    public void processSftpFolderAsync(SourceLocation location, String dateStr, String jobId) {
        processSftpFolderAsync(location, dateStr, jobId, false);
    }

    @SneakyThrows
    @Transactional
    public void processSftpFolderAsync(SourceLocation location, String dateStr, String jobId, boolean isCron) {
        Date date = parseDate(dateStr);
        SftpJobSpec spec = buildJobSpec(location, date, isCron, jobId);

        String remoteTemplate = normalizePath(spec.getRemotePathTemplate());
        
        SourceLocation probeLocation = SourceLocation.builder()
            .sourceType(SourceType.SFTP)
            .hostname(spec.getHostname())
            .port(spec.getPort())
            .username(spec.getUsername())
            .password(spec.getPassword())
            .remotePath(remoteTemplate)
            .localPath(spec.getLocalPathTemplate())   // already effective
            .stagingPath(location.getStagingPath())   // preserved for reference / cleanup
            .build();

        SourceHandler handler = handlerFactory.getHandler("SFTP");

        if (pathResolver.hasPlaceholders(remoteTemplate)) {
            String resolvedRemote = normalizePath(
                    pathResolver.resolve(remoteTemplate, date, spec.getFileConfig()));

            if (!handler.remotePathExists(probeLocation, resolvedRemote)) {
                String reason = "Remote directory does not exist: " + resolvedRemote;
                if (isCron) {
                    alertService.sendFailureAlert(location, reason);
                }
                throw new ResourceNotFoundException(reason);
            }
        } else {
            if (!handler.remotePathExists(probeLocation, remoteTemplate)) {
                String reason = "Remote base path does not exist or is not accessible: " + remoteTemplate;
                if (isCron) {
                    alertService.sendFailureAlert(location, reason);
                }
                throw new ResourceNotFoundException(reason);
            }
        }

        asyncExecutor.executeFolder(spec)
                .whenComplete((result, throwable) -> {
                    if (throwable != null) {
                        log.error("SFTP folder download failed. JobId={}", jobId, throwable);
                        if (isCron) {
                            alertService.sendFailureAlert(location, throwable.getMessage());
                        }
                        return;
                    }
                    log.info("SFTP folder download completed successfully. JobId={}, Result={}",
                            jobId, result);
                });
    }

    private Optional<String> resolveEmail(String nameOrEmail) {
        if (nameOrEmail == null) return Optional.empty();
        if (nameOrEmail.contains("@")) return Optional.of(nameOrEmail);
        return userRepository.findByEmail(nameOrEmail).map(u -> u.getEmail());
    }


    public ConnectionTestResponse testSftpConnection(SourceLocation location) {
        Session session = null;
        try {
            validateSourceType(location);
            validateSftpConfig(location);

            log.info("Testing SFTP connection to {}:{} :{}", location.getHostname(), location.getPort(),"***");

            JSch jsch = new JSch();
            String host       = location.getHostname();
            int    port       = location.getPort() != null ? location.getPort() : 22;
            String username   = location.getUsername();
            String password   = location.getPassword();
            String remotePath = location.getRemotePath();
            log.info("Host={}, Port={}, Username={}, Password={}",
                    host,
                    port,
                    username,
                    "***");
            if (password == null || password.isBlank()) {
                // If no password specified, try finding a valid SSH key
                String validKeyPath = findValidSshKeyPath();
                jsch.addIdentity(validKeyPath);
            }

            session = jsch.getSession(username, host, port);
            if (password != null && !password.isBlank()) {
                session.setPassword(password);
            }
            session.setConfig("StrictHostKeyChecking", "no");
            session.setTimeout(5000);
            session.connect();

            if (session.isConnected()) {
                boolean canAccessPath = testRemotePathAccess(session, remotePath);
                return ConnectionTestResponse.success(host, port, username, canAccessPath,
                        remotePath != null ? remotePath : "/");
            } else {
                throw new JSchException("Connection failed - session not connected");
            }

        } catch (ApiException e) {
            log.error("SFTP connection validation failed: {}", e.getMessage());
            return ConnectionTestResponse.failure(e.getMessage(), "VALIDATION_ERROR", e.getErrorCode());
        } catch (JSchException e) {
            log.error("SFTP connection failed: {}", e.getMessage());
            return ConnectionTestResponse.failure(extractConnectionError(e), "CONNECTION_ERROR");
        } catch (Exception e) {
            if (e instanceof ResourceNotFoundException) {
                log.error("SFTP Key resource not found: {}", e.getMessage());
                return ConnectionTestResponse.failure(e.getMessage(), "RESOURCE_NOT_FOUND");
            }
            log.error("Unexpected error testing SFTP connection: {}", e.getMessage());
            return ConnectionTestResponse.failure("Unexpected error: " + e.getMessage(), "UNEXPECTED_ERROR");
        } finally {
            if (session != null && session.isConnected()) {
                session.disconnect();
                log.debug("Test session disconnected");
            }
        }
    }

    private String findValidSshKeyPath() {
        if (configuredSshKeyPath != null && !configuredSshKeyPath.isBlank()) {
            File keyFile = new File(configuredSshKeyPath);
            if (keyFile.exists() && keyFile.isFile()) {
                return configuredSshKeyPath;
            }
            log.warn("Configured SSH key path does not exist or is not a file: {}", configuredSshKeyPath);
        }

        String defaultKey = System.getProperty("user.home") + File.separator + ".ssh" + File.separator + "id_ed25519";
        File defaultFile = new File(defaultKey);
        if (defaultFile.exists() && defaultFile.isFile()) {
            return defaultKey;
        }

        throw new ResourceNotFoundException("SSH private key could not be found at configured path (" 
            + configuredSshKeyPath + ") or default path (" + defaultKey + ")");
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
                    log.warn("Remote path may not exist or be accessible: {}", remotePath);
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            log.warn("Could not test remote path access: {}", e.getMessage());
            return false;
        } finally {
            if (channelSftp != null && channelSftp.isConnected()) channelSftp.disconnect();
        }
    }

    private void validateSourceType(SourceLocation location) {
        if (location.getSourceType() != SourceType.SFTP) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Expected SFTP source type", "INVALID_SOURCE_TYPE");
        }
    }

    private void validateSftpConfig(SourceLocation src) {
        if (src.getHostname() == null || src.getUsername() == null
                || src.getRemotePath() == null || src.getLocalPath() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Missing SFTP config fields (hostname/username/remotePath/localPath)",
                    "INVALID_SFTP_CONFIG");
        }
    }

    private void validateFileConfig(FileConfig config) {
        if (config == null || config.getFileName() == null || config.getFileName().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "File config missing or has no fileName", "FILE_CONFIG_DISABLED");
        }
    }

    private Date parseDate(String dateStr) throws Exception {
        if (dateStr == null || dateStr.isEmpty()) return null;
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);
        return sdf.parse(dateStr);
    }

    private String normalizePath(String p) {
        if (p == null) return null;
        return p.replace("\\", "/").replaceAll("/+", "/");
    }

    private String extractConnectionError(JSchException e) {
        String message = e.getMessage();
        if (message == null)                                        return "Unknown connection error";
        if (message.contains("Auth fail") ||
                message.contains("authentication failure"))         return "Authentication failed - Invalid username or password";
        if (message.contains("Connection refused"))                 return "Connection refused - Check hostname and port";
        if (message.contains("UnknownHostException"))               return "Unknown host - Check hostname";
        if (message.contains("timeout"))                            return "Connection timeout - Server not responding";
        if (message.contains("network is unreachable"))             return "Network unreachable - Check network connectivity";
        if (message.contains("invalid privatekey"))                 return "Invalid SSH key";
        return message;
    }

    public String safeDecrypt(String value) {
        if (value == null || value.isBlank()) return value;
        byte[] keyBytes = HexFormat.of().parseHex(secretHashKey);
        SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");
        Cipher cipher = null;
        try {
            cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        } catch (NoSuchAlgorithmException | NoSuchPaddingException e) {
            log.error("Cipher init failed", e);
        }
        try {
            cipher.init(Cipher.DECRYPT_MODE, keySpec);
            byte[] decoded = Base64.getDecoder().decode(value);
            return new String(cipher.doFinal(decoded), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("Failed to decrypt value, returning as-is: {}", value);
            return value;
        }
    }

   /**
     * When post_rename_move_enabled is on, the SFTP layer should land files in
     * staging_path so the downstream rename/move step can pick them up.
     */
    private boolean shouldUseStagingPath(SourceLocation location) {
        return Boolean.TRUE.equals(location.getPostRenameMoveEnabled());
    }

    /**
     * Effective local (landing) path for this SourceLocation.
     * - postRenameMoveEnabled = true  → staging_path
     * - otherwise                     → local_path
     */
    private String resolveEffectiveLocalPath(SourceLocation location) {
        if (shouldUseStagingPath(location)) {
            String staging = location.getStagingPath();
            if (staging == null || staging.isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        MISSING_STAGING_PATH_MSG, "MISSING_STAGING_PATH");
            }
            log.info("postRenameMoveEnabled=true — overriding localPath=[{}] with stagingPath=[{}] for location id={}",
                    location.getLocalPath(), staging, location.getId());
            return staging;
        }
        return location.getLocalPath();
    }


    private SourceLocation withEffectiveLocalPath(SourceLocation location) {
        String effective = resolveEffectiveLocalPath(location);
        if (Objects.equals(effective, location.getLocalPath())) {
            return location;
        }

        return SourceLocation.builder()
                .id(location.getId())
                .sourceType(location.getSourceType())
                .localPath(effective)
                .remotePath(location.getRemotePath())
                .hostname(location.getHostname())
                .port(location.getPort())
                .username(location.getUsername())
                .password(location.getPassword())
                .stagingPath(location.getStagingPath())
                .postRenameMoveEnabled(location.getPostRenameMoveEnabled())
                .renameFilesEnabled(location.getRenameFilesEnabled())
                .createdBy(location.getCreatedBy())
                .updatedBy(location.getUpdatedBy())
                .createdByEmail(location.getCreatedByEmail())
                .updatedByEmail(location.getUpdatedByEmail())
                .build();
    }
}
