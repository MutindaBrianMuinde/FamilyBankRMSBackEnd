package co.ke.emtechhousee.emtr.Utils.Sftp.handler;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.Utils.Sftp.components.LocalPathValidator;
import co.ke.emtechhousee.emtr.Utils.Sftp.components.PathResolver;
import co.ke.emtechhousee.emtr.Utils.Sftp.strategy.SourceHandler;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.jcraft.jsch.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service("SFTP")
@RequiredArgsConstructor
@Slf4j
public class SftpSourceHandler implements SourceHandler {

    @Value("${secret.key}")
    private String secretHashKey;

    @Value("${sftp.ssh-key-path:}")
    private String configuredSshKeyPath;

    private final PathResolver pathResolver;
    private final LocalPathValidator localPathValidator;
    private final FileProgressTracker progressTracker;

    /**
     * Re-entrancy guard per remote folder.
     * Prevents the scheduler from launching the same folder download twice
     * (which previously caused duplicated log floods and stuck threads).
     */
    private final Set<String> inFlightFolders = ConcurrentHashMap.newKeySet();

    // ---------------------------------------------------------------------
    // Single-file download
    // ---------------------------------------------------------------------
    @Override
    public void process(SourceLocation location, FileConfig fileConfig, Date date, String sessionId) throws Exception {
        Session session = null;
        ChannelSftp channelSftp = null;
        boolean tracking = sessionId != null;
        try {
            String resolvedRemoteDir = normalizePath(
                    pathResolver.resolve(location.getRemotePath(), date, fileConfig));
            String resolvedLocalDir = normalizePath(
                    pathResolver.resolve(location.getLocalPath(), date, fileConfig));
            localPathValidator.ensurePath(location.getLocalPath(), resolvedLocalDir);

            String localFileName = buildFileName(fileConfig, date);

            log.info("SFTP single-file download | remote dir=[{}] expected=[{}] | local dir=[{}]",
                    resolvedRemoteDir, localFileName, resolvedLocalDir);

            JSch jsch = new JSch();
            String password = location.getPassword();
            if (password == null || password.isBlank()) {
                jsch.addIdentity(findValidSshKeyPath());
            }
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            if (password != null && !password.isBlank()) {
                session.setPassword(safeDecrypt(password));
            }
            session.setConfig("StrictHostKeyChecking", "no");
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            ChannelSftp.LsEntry matched = findMatchingRemoteFile(channelSftp, resolvedRemoteDir, fileConfig, date);
            String fileName = matched.getFilename();

            log.info("SFTP single-file download | matched=[{}/{}] -> local=[{}/{}]",
                    resolvedRemoteDir, fileName, resolvedLocalDir, localFileName);

            String localFilePath = resolvedLocalDir + File.separator + localFileName;
            File localFile = new File(localFilePath);
            if (localFile.exists()) {
                throw new DuplicateKeyException("File already exists: " + localFilePath);
            }

            String remoteFilePath = resolvedRemoteDir + "/" + fileName;
            String tempFilePath = localFilePath + ".part";

            long expected = matched.getAttrs().getSize();
            if (tracking) progressTracker.start(sessionId, remoteFilePath, localFilePath, expected);

            try {
                Files.deleteIfExists(Paths.get(tempFilePath));
                channelSftp.get(remoteFilePath, tempFilePath);

                long actual = Files.size(Paths.get(tempFilePath));
                if (actual != expected) {
                    throw new IOException("File size mismatch for " + fileName
                            + ": expected=" + expected + ", got=" + actual);
                }

                Files.move(Paths.get(tempFilePath), Paths.get(localFilePath),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);

                if (tracking) {
                    progressTracker.addBytes(sessionId, actual, localFileName);
                    progressTracker.complete(sessionId);
                }

                log.info("Downloaded successfully: {} -> {}", remoteFilePath, localFilePath);

            } catch (Exception e) {
                silentDelete(tempFilePath);
                silentDeleteIfEmpty(localFilePath);
                if (tracking) progressTracker.fail(sessionId, e.getMessage());
                throw e;
            }

        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }
    }

    // ---------------------------------------------------------------------
    // Folder download (bulk)
    // ---------------------------------------------------------------------
    @Override
    public boolean downloadFolder(SourceLocation location, String remoteFolder,
                                  String localFolder, String sessionId) throws Exception {

        // Re-entrancy guard: bail out early if another run is already on this folder
        String guardKey = location.getHostname() + "|" + location.getUsername() + "|" + remoteFolder;
        if (!inFlightFolders.add(guardKey)) {
            log.warn("Folder download already in progress, skipping duplicate run: {}", remoteFolder);
            return false;
        }

        Session session = null;
        ChannelSftp channelSftp = null;
        boolean tracking = sessionId != null;

        try {
            JSch jsch = new JSch();
            String password = location.getPassword();
            if (password == null || password.isBlank()) {
                jsch.addIdentity(findValidSshKeyPath());
            }
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            if (password != null && !password.isBlank()) {
                session.setPassword(safeDecrypt(password));
            }
            session.setConfig("StrictHostKeyChecking", "no");
            session.setTimeout(30000);
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            try {
                channelSftp.cd(remoteFolder);
            } catch (SftpException e) {
                log.warn("Remote folder does not exist or is not accessible: {}", remoteFolder);
                return false;
            }

            Files.createDirectories(Paths.get(localFolder));

            List<FileInfo> allFiles = new ArrayList<>();
            listAllFiles(channelSftp, remoteFolder, localFolder, "", allFiles);

            log.info("Found {} files under {}", allFiles.size(), remoteFolder);

            long totalBytes = allFiles.stream().mapToLong(FileInfo::getSize).sum();
            if (tracking) progressTracker.start(sessionId, remoteFolder, localFolder, totalBytes);

            int downloaded = 0;
            int skipped = 0;
            int failed = 0;

            try {
                for (FileInfo file : allFiles) {
                    File lf = new File(file.getLocalPath());

                    // Fast path: already fully downloaded -> no FS writes, no per-file log
                    if (lf.exists() && lf.length() == file.getSize()) {
                        skipped++;
                        if (tracking) {
                            progressTracker.addBytes(sessionId, file.getSize(), file.getRelativePath());
                        }
                        continue;
                    }

                    boolean ok = downloadFile(channelSftp, file);
                    if (ok) {
                        downloaded++;
                        if (tracking) {
                            progressTracker.addBytes(sessionId, file.getSize(), file.getRelativePath());
                        }
                    } else {
                        failed++;
                    }
                }
            } catch (Exception e) {
                if (tracking) progressTracker.fail(sessionId, e.getMessage());
                throw e;
            }

            // Single summary log line per folder — this replaces thousands of DEBUG lines
            log.info("Folder [{}] complete | total={} downloaded={} skipped={} failed={}",
                    remoteFolder, allFiles.size(), downloaded, skipped, failed);

            boolean allSucceeded = failed == 0;
            if (tracking) {
                if (allSucceeded) {
                    progressTracker.complete(sessionId);
                } else {
                    progressTracker.fail(sessionId,
                            failed + "/" + allFiles.size() + " files failed");
                }
            }

            return allSucceeded;

        } finally {
            inFlightFolders.remove(guardKey);
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }
    }

    // ---------------------------------------------------------------------
    // Directory listing / discovery helpers
    // ---------------------------------------------------------------------
    @Override
    public List<String> findMatchingDirectories(SourceLocation location, String baseRemotePath,
                                                String dateSuffix) throws Exception {
        Session session = null;
        ChannelSftp channelSftp = null;
        List<String> matches = new ArrayList<>();

        try {
            JSch jsch = new JSch();
            String password = location.getPassword();
            if (password == null || password.isBlank()) {
                jsch.addIdentity(findValidSshKeyPath());
            }
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            if (password != null && !password.isBlank()) {
                session.setPassword(safeDecrypt(password));
            }
            session.setConfig("StrictHostKeyChecking", "no");
            session.setTimeout(30000);
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            @SuppressWarnings("unchecked")
            Vector<ChannelSftp.LsEntry> entries = channelSftp.ls(baseRemotePath);
            for (ChannelSftp.LsEntry entry : entries) {
                String name = entry.getFilename();
                if (".".equals(name) || "..".equals(name)) continue;
                if (entry.getAttrs().isDir() && name.contains(dateSuffix)) {
                    matches.add(name);
                }
            }
        } catch (SftpException e) {
            log.warn("Remote path not accessible: {} -> {}", baseRemotePath, e.getMessage());
        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }

        return matches;
    }

    @Override
    public boolean remotePathExists(SourceLocation location, String remotePath) throws Exception {
        Session session = null;
        ChannelSftp channelSftp = null;
        try {
            JSch jsch = new JSch();
            String password = location.getPassword();
            if (password == null || password.isBlank()) {
                jsch.addIdentity(findValidSshKeyPath());
            }
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            if (password != null && !password.isBlank()) {
                session.setPassword(safeDecrypt(password));
            }
            session.setConfig("StrictHostKeyChecking", "no");
            session.setTimeout(15000);
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            try {
                SftpATTRS attrs = channelSftp.stat(remotePath);
                return attrs.isDir();
            } catch (SftpException e) {
                return false;
            }
        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }
    }

    // ---------------------------------------------------------------------
    // Core single-file transfer (used by folder walk)
    // ---------------------------------------------------------------------
    private boolean downloadFile(ChannelSftp channelSftp, FileInfo file) {
        String localFilePath = file.getLocalPath();
        File localFile = new File(localFilePath);
        File tempFile = new File(localFile.getParent(), localFile.getName() + ".part");
        long remoteSize = file.getSize();

        // Fast path — silent, no FS writes at all
        if (localFile.exists() && localFile.length() == remoteSize) {
            return true;
        }

        try {
            Files.createDirectories(Paths.get(localFile.getParent()));

            long resumePosition = 0L;
            boolean resume = false;

            if (tempFile.exists()) {
                long tempSize = tempFile.length();
                if (tempSize == remoteSize) {
                    Files.move(tempFile.toPath(), localFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                    return true;
                } else if (tempSize < remoteSize) {
                    resume = true;
                    resumePosition = tempSize;
                    log.info("Resuming {} from byte {}", file.getRelativePath(), resumePosition);
                } else {
                    Files.deleteIfExists(tempFile.toPath());
                }
            }

            if (resume) {
                try (FileOutputStream fos = new FileOutputStream(tempFile, true)) {
                    channelSftp.get(file.getRemotePath(), fos, null,
                            ChannelSftp.RESUME, resumePosition);
                }
            } else {
                channelSftp.get(file.getRemotePath(), tempFile.getAbsolutePath());
            }

            long downloadedSize = Files.size(tempFile.toPath());
            if (downloadedSize != remoteSize) {
                log.error("File size mismatch for {}. Expected={}, Actual={}",
                        file.getRelativePath(), remoteSize, downloadedSize);
                return false;
            }

            Files.move(tempFile.toPath(), localFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            return true;

        } catch (Exception e) {
            log.error("Failed downloading {}", file.getRemotePath(), e);
            try {
                if (localFile.exists() && localFile.length() == 0L) {
                    Files.deleteIfExists(localFile.toPath());
                }
            } catch (Exception ignored) {
                // best effort cleanup
            }
            return false;
        }
    }

    // ---------------------------------------------------------------------
    // Recursive listing
    // ---------------------------------------------------------------------
    private void listAllFiles(ChannelSftp channelSftp, String remotePath,
                              String localBasePath, String relativePath,
                              List<FileInfo> files) throws SftpException {

        @SuppressWarnings("unchecked")
        Vector<ChannelSftp.LsEntry> entries = channelSftp.ls(remotePath);

        for (ChannelSftp.LsEntry entry : entries) {
            String name = entry.getFilename();
            if (".".equals(name) || "..".equals(name)) continue;

            String newRelativePath = relativePath.isEmpty()
                    ? name
                    : relativePath + File.separator + name;

            if (entry.getAttrs().isDir()) {
                listAllFiles(channelSftp, remotePath + "/" + name,
                        localBasePath, newRelativePath, files);
            } else {
                files.add(new FileInfo(
                        remotePath + "/" + name,
                        newRelativePath,
                        entry.getAttrs().getSize(),
                        localBasePath
                ));
            }
        }
    }

    // ---------------------------------------------------------------------
    // Remote filename resolution for single-file downloads
    // ---------------------------------------------------------------------
    private ChannelSftp.LsEntry findMatchingRemoteFile(ChannelSftp channelSftp, String remoteDir,
                                                       FileConfig fileConfig, Date date) throws SftpException {
        String base = fileConfig.getFileName();
        String ext = fileConfig.getFileExtension();
        if (!ext.startsWith(".")) ext = "." + ext;

        Boolean hasDate = fileConfig.getFileHasDate();
        String dateFormat = fileConfig.getFileDateFormat();

        String expectedPrefix;
        if (pathResolver.hasPlaceholders(base)) {
            expectedPrefix = pathResolver.resolve(base, date, fileConfig);
        } else if (Boolean.TRUE.equals(hasDate) && dateFormat != null && !dateFormat.isBlank()) {
            String dateSuffix = new SimpleDateFormat(dateFormat).format(date).toUpperCase(Locale.ENGLISH);
            expectedPrefix = base + dateSuffix;
        } else {
            expectedPrefix = base;
        }

        String normalizedPrefix = normalize(expectedPrefix);
        String normalizedExt = ext.toLowerCase(Locale.ENGLISH);

        Vector<ChannelSftp.LsEntry> entries;
        try {
            entries = channelSftp.ls(remoteDir);
        } catch (SftpException e) {
            throw new ResourceNotFoundException(
                    "Remote directory not accessible: [" + remoteDir + "] - " + e.getMessage());
        }

        List<ChannelSftp.LsEntry> matches = new ArrayList<>();
        for (ChannelSftp.LsEntry entry : entries) {
            if (entry.getAttrs().isDir()) continue;
            String name = entry.getFilename();
            if (".".equals(name) || "..".equals(name)) continue;
            if (!name.toLowerCase(Locale.ENGLISH).endsWith(normalizedExt)) continue;
            if (!normalize(name).startsWith(normalizedPrefix)) continue;
            matches.add(entry);
        }

        if (matches.isEmpty()) {
            throw new ResourceNotFoundException(
                    "No remote file found in [" + remoteDir + "] matching config id=" + fileConfig.getId()
                            + " (expected prefix '" + expectedPrefix + "', extension '" + ext + "')");
        }

        if (matches.size() > 1) {
            matches.sort((a, b) -> b.getAttrs().getMTime() - a.getAttrs().getMTime());
            log.warn("Multiple files matched config id={} in [{}] - picking most recent: {} (others: {})",
                    fileConfig.getId(), remoteDir, matches.get(0).getFilename(),
                    matches.stream().skip(1)
                            .map(ChannelSftp.LsEntry::getFilename)
                            .collect(Collectors.joining(", ")));
        }
        return matches.get(0);
    }

    // ---------------------------------------------------------------------
    // Filename / path helpers
    // ---------------------------------------------------------------------
    private String buildFileName(FileConfig fileConfig, Date date) {
        String base = fileConfig.getFileName();
        String ext = fileConfig.getFileExtension();
        if (!ext.startsWith(".")) ext = "." + ext;

        if (pathResolver.hasPlaceholders(base)) {
            String resolvedBase = pathResolver.resolve(base, date, fileConfig);
            return resolvedBase + ext;
        }
        Boolean hasDate = fileConfig.getFileHasDate();
        String dateFormat = fileConfig.getFileDateFormat();

        if (Boolean.TRUE.equals(hasDate) && dateFormat != null && !dateFormat.isBlank()) {
            String dateSuffix = new SimpleDateFormat(dateFormat)
                    .format(date)
                    .toUpperCase(Locale.ENGLISH);
            return base + dateSuffix + ext;
        }
        return base + ext;
    }

    private String normalizePath(String p) {
        if (p == null) return null;
        return p.replace("\\", "/").replaceAll("/+", "/").replaceAll("/$", "");
    }

    private String normalize(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9]", "");
    }

    private void silentDelete(String path) {
        try { Files.deleteIfExists(Paths.get(path)); } catch (Exception ignore) { }
    }

    private void silentDeleteIfEmpty(String path) {
        try {
            Path p = Paths.get(path);
            if (Files.exists(p) && Files.size(p) == 0L) Files.delete(p);
        } catch (Exception ignore) { }
    }

    // ---------------------------------------------------------------------
    // SSH key discovery
    // ---------------------------------------------------------------------
    private String findValidSshKeyPath() {
        if (configuredSshKeyPath != null && !configuredSshKeyPath.isBlank()) {
            File keyFile = new File(configuredSshKeyPath);
            if (keyFile.exists() && keyFile.isFile()) {
                return configuredSshKeyPath;
            }
            log.warn("Configured SSH key path does not exist or is not a file: {}", configuredSshKeyPath);
        }

        String defaultKey = System.getProperty("user.home") + "/.ssh/id_rsa";
        File defaultFile = new File(defaultKey);
        if (defaultFile.exists() && defaultFile.isFile()) {
            return defaultKey;
        }

        throw new ResourceNotFoundException("SSH private key could not be found at configured path ("
                + configuredSshKeyPath + ") or default path (" + defaultKey + ")");
    }

    // ---------------------------------------------------------------------
    // AES decrypt
    // ---------------------------------------------------------------------
    public String safeDecrypt(String value) {
        if (value == null || value.isBlank()) return value;
        try {
            byte[] keyBytes = HexFormat.of().parseHex(secretHashKey);
            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, keySpec);
            byte[] decodedBytes = Base64.getDecoder().decode(value);
            return new String(cipher.doFinal(decodedBytes), StandardCharsets.UTF_8);
        } catch (NoSuchAlgorithmException | NoSuchPaddingException e) {
            log.error("Encryption/Decryption algorithm not available", e);
            return value;
        } catch (Exception e) {
            log.warn("Failed to decrypt value, returning as-is: {}", value);
            return value;
        }
    }

    // ---------------------------------------------------------------------
    // FileInfo
    // ---------------------------------------------------------------------
    @Data
    @AllArgsConstructor
    private static class FileInfo {
        private String remotePath;
        private String relativePath;
        private long size;
        private String baseLocalPath;

        public String getLocalPath() {
            return baseLocalPath + File.separator + relativePath;
        }
    }
}