package co.ke.emtechhousee.emtr.Utils.SFTP.handler;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.Utils.SFTP.strategy.SourceHandler;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import com.jcraft.jsch.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;
import java.util.concurrent.atomic.AtomicInteger;

@Service("SFTP")
@RequiredArgsConstructor
@Slf4j
public class SftpSourceHandler implements SourceHandler {

    private final DownloadProgressTracker progressTracker;

    @Override
    public void process(SourceLocation location, String fileName) throws Exception {
        Session session = null;
        ChannelSftp channelSftp = null;
        try {
            JSch jsch = new JSch();
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            session.setPassword(location.getPassword());
            session.setConfig("StrictHostKeyChecking", "no");
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            Path localDir = Paths.get(location.getLocalPath());
            Files.createDirectories(localDir);
            String localFilePath = localDir.resolve(fileName).toString();

            File localFile = new File(localFilePath);
            if (localFile.exists()) {
                throw new DuplicateKeyException("File already exists: " + localFilePath);
            }

            String remoteFilePath = location.getRemotePath() + File.separator + fileName;

            try (FileOutputStream fos = new FileOutputStream(localFilePath)) {
                channelSftp.get(remoteFilePath, fos);
            }
        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }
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

            log.info("Found {} files to download", allFiles.size());

            ForkJoinPool pool = new ForkJoinPool(4);
            AtomicInteger successCount = new AtomicInteger(0);

            try {
                pool.invoke(new DownloadTask(
                        channelSftp,
                        allFiles,
                        0,
                        allFiles.size(),
                        sessionId,
                        successCount
                ));
            } finally {
                pool.shutdown();
            }

            return successCount.get() == allFiles.size();

        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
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

            try {
                Files.createDirectories(Paths.get(localFile.getParent()));

                long resumePosition = 0;
                boolean resume = false;

                if (localFile.exists()) {
                    long localSize = localFile.length();
                    long remoteSize = file.getSize();

                    if (localSize == remoteSize) {
                        log.debug("File already complete: {}", localFilePath);
                        return true;
                    }

                    if (localSize < remoteSize) {
                        SftpATTRS attrs = channelSftp.stat(file.getRemotePath());
                        if (attrs.getSize() == remoteSize) {
                            resumePosition = localSize;
                            resume = true;
                            log.info("Resuming download: {} ({}/{})",
                                    file.getRelativePath(), localSize, remoteSize);
                        } else {
                            log.warn("Remote file changed, restarting: {}", file.getRelativePath());
                            Files.delete(localFile.toPath());
                        }
                    } else {
                        log.warn("Local file larger than remote, restarting: {}", file.getRelativePath());
                        Files.delete(localFile.toPath());
                    }
                }

                if (sessionId != null) {
                    progressTracker.updateFileStart(sessionId, file.getRelativePath(), file.getSize());
                }

                // Download with progress monitoring
                try (RandomAccessFile raf = new RandomAccessFile(localFile, "rw")) {
                    if (resume) {
                        raf.seek(resumePosition);
                    }

                    long finalResumePosition = resumePosition;
                    SftpProgressMonitor monitor = new SftpProgressMonitor() {
                        private long total = 0;
                        private long transferred = finalResumePosition;

                        @Override
                        public void init(int op, String src, String dest, long max) {
                            this.total = max;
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
                            log.debug("Completed download: {} ({} bytes)",
                                    file.getRelativePath(), transferred);
                        }
                    };

                    if (resume) {
                        downloadWithResume(channelSftp, file.getRemotePath(), localFile, resumePosition, monitor);
                    } else {
                        channelSftp.get(file.getRemotePath(), new FileOutputStream(localFile), monitor);
                    }
                }

                long downloadedSize = Files.size(localFile.toPath());
                if (downloadedSize != file.getSize()) {
                    log.error("File size mismatch: expected {}, got {}",
                            file.getSize(), downloadedSize);
                    return false;
                }

                return true;

            } catch (Exception e) {
                log.error("Error downloading file {}: {}", file.getRemotePath(), e.getMessage());
                return false;
            }
        }

        private void downloadWithResume(ChannelSftp channelSftp, String remotePath,
                                        File localFile, long resumePosition,
                                        SftpProgressMonitor monitor) throws Exception {
            // Create temp file for remaining data
            File tempFile = new File(localFile.getParent(), localFile.getName() + ".part");

            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                channelSftp.get(remotePath, fos, monitor, ChannelSftp.RESUME, resumePosition);
            }

            // Append temp file to original
            try (RandomAccessFile raf = new RandomAccessFile(localFile, "rw");
                 FileInputStream fis = new FileInputStream(tempFile)) {

                raf.seek(resumePosition);
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = fis.read(buffer)) != -1) {
                    raf.write(buffer, 0, bytesRead);
                }
            }

            // Delete temp file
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