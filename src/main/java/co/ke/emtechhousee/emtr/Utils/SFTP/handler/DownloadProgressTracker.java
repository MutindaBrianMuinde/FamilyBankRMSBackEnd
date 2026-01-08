package co.ke.emtechhousee.emtr.Utils.SFTP.handler;

import lombok.Data;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class DownloadProgressTracker {
    private final Map<String, SessionProgress> sessions = new ConcurrentHashMap<>();

    public void startSession(String sessionId, String remotePath, String localPath) {
        SessionProgress progress = new SessionProgress();
        progress.setSessionId(sessionId);
        progress.setRemotePath(remotePath);
        progress.setLocalPath(localPath);
        progress.setStatus("INITIALIZING");
        progress.setStartTime(System.currentTimeMillis());
        sessions.put(sessionId, progress);
    }

    public void setTotalFiles(String sessionId, int totalFiles) {
        SessionProgress progress = sessions.get(sessionId);
        if (progress != null) {
            progress.setTotalFiles(totalFiles);
            progress.setStatus("DOWNLOADING");
        }
    }

    public void updateFileStart(String sessionId, String fileName, long fileSize) {
        SessionProgress progress = sessions.get(sessionId);
        if (progress != null) {
            progress.setCurrentFile(fileName);
            progress.setCurrentFileBytes(0);
            progress.setCurrentFileTotalBytes(fileSize);
            progress.setCurrentFileStartTime(System.currentTimeMillis());
        }
    }

    public void updateFileProgress(String sessionId, long bytesDownloaded) {
        SessionProgress progress = sessions.get(sessionId);
        if (progress != null) {
            progress.setCurrentFileBytes(bytesDownloaded);
        }
    }

    public void incrementCompleted(String sessionId) {
        SessionProgress progress = sessions.get(sessionId);
        if (progress != null) {
            progress.incrementCompleted();
            progress.setCurrentFile(null);
            progress.setCurrentFileBytes(0);
            progress.setCurrentFileTotalBytes(0);
        }
    }

    public void completeSession(String sessionId) {
        SessionProgress progress = sessions.get(sessionId);
        if (progress != null) {
            progress.setStatus("COMPLETED");
            progress.setEndTime(System.currentTimeMillis());
        }
    }

    public void failSession(String sessionId, String errorMessage) {
        SessionProgress progress = sessions.get(sessionId);
        if (progress != null) {
            progress.setStatus("FAILED");
            progress.setErrorMessage(errorMessage);
            progress.setEndTime(System.currentTimeMillis());
        }
    }

    public SessionProgress getSessionProgress(String sessionId) {
        return sessions.get(sessionId);
    }

    public void removeSession(String sessionId) {
        sessions.remove(sessionId);
    }

    @Data
    public static class SessionProgress {
        private String sessionId;
        private String remotePath;
        private String localPath;
        private String status;
        private long startTime;
        private Long endTime;
        private int totalFiles;
        private int completedFiles;
        private String currentFile;
        private long currentFileBytes;
        private long currentFileTotalBytes;
        private Long currentFileStartTime;
        private String errorMessage;

        public void incrementCompleted() {
            completedFiles++;
        }

        public double getOverallProgress() {
            if (totalFiles == 0) return 0;
            return (double) completedFiles / totalFiles * 100;
        }

        public double getCurrentFileProgress() {
            if (currentFileTotalBytes == 0) return 0;
            return (double) currentFileBytes / currentFileTotalBytes * 100;
        }

        public Long getElapsedTime() {
            if (startTime == 0) return 0L;
            long end = endTime != null ? endTime : System.currentTimeMillis();
            return end - startTime;
        }
    }
}