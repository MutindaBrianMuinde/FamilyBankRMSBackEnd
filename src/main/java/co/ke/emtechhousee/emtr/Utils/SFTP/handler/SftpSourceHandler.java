package co.ke.emtechhousee.emtr.Utils.SFTP.handler;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.Utils.SFTP.strategy.SourceHandler;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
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
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;
import java.util.concurrent.atomic.AtomicInteger;

@Service("SFTP")
@RequiredArgsConstructor
@Slf4j
public class SftpSourceHandler implements SourceHandler {
    @Value("${secret.key}")
    private String secretHashKey;
    private final DownloadProgressTracker progressTracker;

    @Override
    public void process(SourceLocation location, String fileName) throws Exception {
        Session session = null;
        ChannelSftp channelSftp = null;
        try {
            JSch jsch = new JSch();
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            session.setPassword(safeDecrypt(location.getPassword()));
            session.setConfig("StrictHostKeyChecking", "no");
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            Path localDir = Paths.get(location.getLocalPath());
            Files.createDirectories(localDir);
            String localFilePath = localDir.resolve(fileName).toString();
            String tempFilePath = localFilePath + ".part";

            File localFile = new File(localFilePath);
            if (localFile.exists()) {
                throw new DuplicateKeyException("File already exists: " + localFilePath);
            }

            String remoteFilePath = location.getRemotePath() + File.separator + fileName;

            try {
                Files.deleteIfExists(Paths.get(tempFilePath));

                channelSftp.get(remoteFilePath, tempFilePath);

                long expected = channelSftp.stat(remoteFilePath).getSize();
                long actual = Files.size(Paths.get(tempFilePath));
                if (actual != expected) {
                    throw new IOException("File size mismatch for " + fileName + ": expected=" + expected + ", got=" + actual);
                }

                Files.move(Paths.get(tempFilePath), Paths.get(localFilePath),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                try {
                    Files.deleteIfExists(Paths.get(tempFilePath));
                } catch (Exception ignore) {
                }
                try {
                    if (Files.exists(Paths.get(localFilePath)) && Files.size(Paths.get(localFilePath)) == 0L) {
                        Files.delete(Paths.get(localFilePath));
                    }
                } catch (Exception ignore) {
                }
                throw e;
            }
        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }
    }


    @Override
    public List<String> findMatchingDirectories(SourceLocation location, String baseRemotePath, String dateSuffix) throws Exception {
        Session session = null;
        ChannelSftp channelSftp = null;
        List<String> matches = new ArrayList<>();

        try {
            JSch jsch = new JSch();
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            session.setPassword(location.getPassword());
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
    public boolean downloadFolder(SourceLocation location, String remoteFolder,
                                  String localFolder, String sessionId) throws Exception {

        Session session = null;
        ChannelSftp channelSftp = null;

        try {
            JSch jsch = new JSch();
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            session.setPassword(location.getPassword());
            session.setConfig("StrictHostKeyChecking", "no");
            session.setTimeout(30000);
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            try {
                channelSftp.cd(remoteFolder);
            } catch (SftpException e) {
                return false;
            }

            Path localPath = Paths.get(localFolder);
            Files.createDirectories(localPath);

            List<FileInfo> allFiles = new ArrayList<>();
            listAllFiles(channelSftp, remoteFolder, localFolder, "", allFiles);

            if (sessionId != null) {
                progressTracker.setTotalFiles(sessionId, allFiles.size());
            }

            log.info("Found {} files to download from {}", allFiles.size(), remoteFolder);

            int successCount = 0;
            for (FileInfo fi : allFiles) {
                try {
                    if (downloadFile(channelSftp, fi, sessionId)) {
                        successCount++;
                    }
                } finally {
                    if (sessionId != null) {
                        progressTracker.incrementCompleted(sessionId);
                    }
                }
            }

            return successCount == allFiles.size();

        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }
    }

    public String safeDecrypt(String value)   {
        if (value == null || value.isBlank()) {
            return value;
        }
        String secretKey = secretHashKey;
        byte[] keyBytes = HexFormat.of().parseHex(secretKey);
        SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");

        javax.crypto.Cipher cipher = null;
        try {
            cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding");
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

    private boolean downloadFile(ChannelSftp channelSftp, FileInfo file, String sessionId) {
        String localFilePath = file.getLocalPath();
        File localFile = new File(localFilePath);
        File tempFile = new File(localFile.getParent(), localFile.getName() + ".part");

        try {
            Files.createDirectories(Paths.get(localFile.getParent()));

            long remoteSize = file.getSize();

            if (localFile.exists() && localFile.length() == remoteSize) {
                log.debug("File already complete: {}", localFilePath);
                return true;
            }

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
                    log.info("Resuming download: {} ({}/{})", file.getRelativePath(), tempSize, remoteSize);
                } else {
                    Files.deleteIfExists(tempFile.toPath());
                }
            }

            if (sessionId != null) {
                progressTracker.updateFileStart(sessionId, file.getRelativePath(), remoteSize);
            }

            long finalResumePosition = resumePosition;
            SftpProgressMonitor monitor = new SftpProgressMonitor() {
                private long transferred = finalResumePosition;

                @Override
                public void init(int op, String src, String dest, long max) {
                    log.debug("Starting download: {} ({} bytes)", file.getRelativePath(), max);
                }

                @Override
                public boolean count(long count) {
                    transferred += count;
                    if (sessionId != null) {
                        progressTracker.updateFileProgress(sessionId, transferred);
                    }
                    return true;
                }

                @Override
                public void end() {
                    log.debug("Completed download: {}", file.getRelativePath());
                }
            };

            if (resume) {
                try (FileOutputStream fos = new FileOutputStream(tempFile, true)) {
                    channelSftp.get(file.getRemotePath(), fos, monitor, ChannelSftp.RESUME, resumePosition);
                }
            } else {
                channelSftp.get(file.getRemotePath(), tempFile.getAbsolutePath());
            }

            long downloadedSize = Files.size(tempFile.toPath());
            if (downloadedSize != remoteSize) {
                log.error("File size mismatch: expected {}, got {} for {}", remoteSize, downloadedSize, file.getRelativePath());
                return false;
            }

            Files.move(tempFile.toPath(), localFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);

            return true;

        } catch (Exception e) {
            log.error("Error downloading file {} -> {}: {}: {}", file.getRemotePath(), localFilePath,
                    e.getClass().getSimpleName(), e.getMessage());
            try {
                if (localFile.exists() && localFile.length() == 0L) {
                    Files.deleteIfExists(localFile.toPath());
                }
            } catch (Exception ignore) {
            }
            return false;
        }
    }

    private void listAllFiles(ChannelSftp channelSftp, String remotePath,
                              String localBasePath, String relativePath,
                              List<FileInfo> files) throws SftpException {

        @SuppressWarnings("unchecked")
        Vector<ChannelSftp.LsEntry> entries = channelSftp.ls(remotePath);

        for (ChannelSftp.LsEntry entry : entries) {
            String name = entry.getFilename();
            if (".".equals(name) || "..".equals(name)) continue;

            String newRelativePath = relativePath.isEmpty() ? name : relativePath + File.separator + name;

            if (entry.getAttrs().isDir()) {
                listAllFiles(channelSftp,
                        remotePath + "/" + name,
                        localBasePath,
                        newRelativePath,
                        files);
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

    private class DownloadTask extends RecursiveAction {
        private final ChannelSftp channelSftp;
        private final List<FileInfo> files;
        private final int start;
        private final int end;
        private final String sessionId;
        private final AtomicInteger successCount;
        private static final int THRESHOLD = 3;

        DownloadTask(ChannelSftp channelSftp, List<FileInfo> files, int start, int end,
                     String sessionId, AtomicInteger successCount) {
            this.channelSftp = channelSftp;
            this.files = files;
            this.start = start;
            this.end = end;
            this.sessionId = sessionId;
            this.successCount = successCount;
        }

        @Override
        protected void compute() {
            if (end - start <= THRESHOLD) {
                for (int i = start; i < end; i++) {
                    FileInfo file = files.get(i);
                    try {
                        if (downloadSingleFile(file)) {
                            successCount.incrementAndGet();
                        }
                        if (sessionId != null) {
                            progressTracker.incrementCompleted(sessionId);
                        }
                    } catch (Exception e) {
                        log.error("Failed to download: {}", file.getRemotePath(), e);
                    }
                }
            } else {
                int mid = (start + end) / 2;
                invokeAll(
                        new DownloadTask(channelSftp, files, start, mid, sessionId, successCount),
                        new DownloadTask(channelSftp, files, mid, end, sessionId, successCount)
                );
            }
        }

        private boolean downloadSingleFile(FileInfo file) {
            String localFilePath = file.getLocalPath();
            File localFile = new File(localFilePath);
            File tempFile = new File(localFile.getParent(), localFile.getName() + ".part");

            try {
                Files.createDirectories(Paths.get(localFile.getParent()));

                long remoteSize = file.getSize();


                if (localFile.exists() && localFile.length() == remoteSize) {
                    log.debug("File already complete: {}", localFilePath);
                    return true;
                }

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
                        log.info("Resuming download: {} ({}/{})", file.getRelativePath(), tempSize, remoteSize);
                    } else {
                        Files.deleteIfExists(tempFile.toPath());
                    }
                }

                if (sessionId != null) {
                    progressTracker.updateFileStart(sessionId, file.getRelativePath(), remoteSize);
                }

                long finalResumePosition = resumePosition;
                SftpProgressMonitor monitor = new SftpProgressMonitor() {
                    private long transferred = finalResumePosition;

                    @Override
                    public void init(int op, String src, String dest, long max) {
                        log.debug("Starting download: {} ({} bytes)", file.getRelativePath(), max);
                    }

                    @Override
                    public boolean count(long count) {
                        transferred += count;
                        if (sessionId != null) {
                            progressTracker.updateFileProgress(sessionId, transferred);
                        }
                        return true;
                    }

                    @Override
                    public void end() {
                        log.debug("Completed download: {}", file.getRelativePath());
                    }
                };

                if (resume) {
                    try (FileOutputStream fos = new FileOutputStream(tempFile, true)) {
                        channelSftp.get(file.getRemotePath(), fos, monitor, ChannelSftp.RESUME, resumePosition);
                    }
                } else {
                    channelSftp.get(file.getRemotePath(), tempFile.getAbsolutePath());
                }

                long downloadedSize = Files.size(tempFile.toPath());
                if (downloadedSize != remoteSize) {
                    log.error("File size mismatch: expected {}, got {}", remoteSize, downloadedSize);
                    return false;
                }

                Files.move(tempFile.toPath(), localFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);

                return true;

            } catch (Exception e) {
                log.error("Error downloading file {}: {}", file.getRemotePath(), e.getMessage());
                try {
                    if (localFile.exists() && localFile.length() == 0L) {
                        Files.deleteIfExists(localFile.toPath());
                    }
                } catch (Exception ignore) {
                }
                return false;
            }
        }

        private void downloadWithResume(ChannelSftp channelSftp, String remotePath,
                                        File localFile, long resumePosition,
                                        SftpProgressMonitor monitor) throws Exception {

            File tempFile = new File(localFile.getParent(), localFile.getName() + ".part");

            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                channelSftp.get(remotePath, fos, monitor, ChannelSftp.RESUME, resumePosition);
            }

            try (RandomAccessFile raf = new RandomAccessFile(localFile, "rw");
                 FileInputStream fis = new FileInputStream(tempFile)) {

                raf.seek(resumePosition);
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = fis.read(buffer)) != -1) {
                    raf.write(buffer, 0, bytesRead);
                }
            }

            Files.delete(tempFile.toPath());
        }


    }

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