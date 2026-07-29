package co.ke.emtechhousee.emtr.ReconEngine.services;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;


@Component
@RequiredArgsConstructor
public class FileProgressTracker {

    private static final int MILESTONE_STEP = 5;

    private final SimpMessagingTemplate messagingTemplate;
    private final Map<String, SessionState> sessions = new ConcurrentHashMap<>();

    public void start(String jobId) {
        start(jobId, null, null, 0L);
    }

    public void start(String sessionId, String remotePath, String localPath, long totalBytes) {
        SessionState state = new SessionState(totalBytes);
        sessions.put(sessionId, state);
        broadcast(sessionId, new SftpProgress("STARTED", 0, totalBytes, 0, null, remotePath, localPath, Instant.now()));
    }

    public void addBytes(String sessionId, long bytes, String currentFile) {
        SessionState state = sessions.get(sessionId);
        if (state == null) return;

        long transferred = state.transferredBytes.addAndGet(bytes);
        int percentage = state.totalBytes <= 0 ? 100
                : (int) Math.min(100, (transferred * 100) / state.totalBytes);

        long lastMilestone;
        do {
            lastMilestone = state.lastBroadcastPercentage.get();
            if (percentage < lastMilestone + MILESTONE_STEP && percentage < 100) return;
        } while (!state.lastBroadcastPercentage.compareAndSet(lastMilestone, percentage));

        broadcast(sessionId, new SftpProgress("DOWNLOADING", percentage, state.totalBytes, transferred, currentFile, null, null, Instant.now()));
    }

    public void complete(String sessionId) {
        SessionState state = sessions.get(sessionId);
        long total = state != null ? state.totalBytes : 0;
        broadcast(sessionId, new SftpProgress("COMPLETED", 100, total, total, null, null, null, Instant.now()));
        sessions.remove(sessionId);
    }

    public void complete(String sessionId, String message) {
        SessionState state = sessions.get(sessionId);
        long total = state != null ? state.totalBytes : 0;
        broadcast(sessionId, new SftpProgress("COMPLETED", 100, total, total, null, message, null, Instant.now()));
        sessions.remove(sessionId);
    }

    public void fail(String sessionId, String errorMessage) {
        SessionState state = sessions.get(sessionId);
        int lastPct = Math.toIntExact(state != null ? state.lastBroadcastPercentage.get() : 0);
        long transferred = state != null ? state.transferredBytes.get() : 0;
        long total = state != null ? state.totalBytes : 0;
        broadcast(sessionId, new SftpProgress(
                "FAILED", lastPct, total, transferred, null, null, errorMessage, Instant.now()));
        sessions.remove(sessionId);
    }

    public void update(String jobId, String stage, int percentage) {
        SessionState state = sessions.get(jobId);
        long total = state != null ? state.totalBytes : 0;
        long transferred = state != null ? state.transferredBytes.get() : 0;
        if (state != null) {
            state.lastBroadcastPercentage.set(percentage);
        }
        broadcast(jobId, new SftpProgress("IN_PROGRESS", percentage, total, transferred, null, stage, null, Instant.now()));
    }

    private void broadcast(String sessionId, SftpProgress progress) {
        messagingTemplate.convertAndSend("/topic/sftp-progress/" + sessionId, progress);
    }

    private static class SessionState {
        final long totalBytes;
        final AtomicLong transferredBytes = new AtomicLong(0);
        final AtomicLong lastBroadcastPercentage = new AtomicLong(0);
        SessionState(long totalBytes) { this.totalBytes = totalBytes; }
    }

    public record SftpProgress(
            String status,
            int percentage,
            long totalBytes,
            long transferredBytes,
            String currentFile,
            String message,
            String errorMessage,
            Instant updatedAt
    ) {}
}