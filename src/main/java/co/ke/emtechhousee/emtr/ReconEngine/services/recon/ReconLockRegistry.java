package co.ke.emtechhousee.emtr.ReconEngine.services.recon;

import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

@Component
@Slf4j
public class ReconLockRegistry {

    private final ConcurrentHashMap<Long, ReentrantLock> locks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, LockMetadata> lockMetadata = new ConcurrentHashMap<>();

    @Value("${recon.execution.timeout-minutes:30}")
    private int timeoutMinutes;

    @Getter
    public static class LockMetadata {
        private final long key;
        private final Thread holdingThread;
        private final Instant startTime;
        private volatile Instant lastActivityTime;

        public LockMetadata(long key, Thread holdingThread) {
            this.key = key;
            this.holdingThread = holdingThread;
            this.startTime = Instant.now();
            this.lastActivityTime = Instant.now();
        }

        public void updateActivity() {
            this.lastActivityTime = Instant.now();
        }
    }

    public boolean tryAcquire(Long key) {
        ReentrantLock lock = locks.computeIfAbsent(key, k -> new ReentrantLock());
        if (lock.tryLock()) {
            lockMetadata.put(key, new LockMetadata(key, Thread.currentThread()));
            return false;
        }
        return true;
    }

    public void updateActivity(Long key) {
        LockMetadata metadata = lockMetadata.get(key);
        if (metadata != null && metadata.getHoldingThread() == Thread.currentThread()) {
            metadata.updateActivity();
        }
    }

    public void release(Long key) {
        ReentrantLock lock = locks.get(key);

        if (lock == null) {
            return;
        }

        if (!lock.isHeldByCurrentThread()) {
            log.warn("Attempt to release lock for key {} by non owner thread {}", key, Thread.currentThread().getName());
            return;
        }

        try {
            lock.unlock();
            lockMetadata.remove(key);
        } finally {
            if (!lock.isLocked() && !lock.hasQueuedThreads()) {
                locks.remove(key, lock);
            }
        }
    }

    @Scheduled(fixedDelay = 60000)
    public void monitorStuckThreads() {
        Instant now = Instant.now();
        lockMetadata.forEach((key, metadata) -> {
            long idleMinutes = Duration.between(metadata.getLastActivityTime(), now).toMinutes();
            if (idleMinutes >= timeoutMinutes) {
                log.error("DETECTED STUCK RECON THREAD: key={}, thread={}, idleMinutes={}, timeoutMinutes={}. Attempting to interrupt...",
                        key, metadata.getHoldingThread().getName(), idleMinutes, timeoutMinutes);

                metadata.getHoldingThread().interrupt();
            }
        });
    }

    public LockHandle acquire(long key) throws ResourceNotFoundException {
        if (tryAcquire(key)) {
            LockMetadata existing = lockMetadata.get(key);
            String details = (existing != null) ?
                    String.format("Held by thread [%s] since %s. Last activity: %s",
                            existing.getHoldingThread().getName(), existing.getStartTime(), existing.getLastActivityTime())
                    : "Unknown holder";
            log.warn("Reconciliation lock acquisition failed for key {}. {}", key, details);
            throw new ResourceNotFoundException("A similar request is currently being processed. Please wait a few minutes.");
        }
        return new LockHandle(key, this);
    }

    public static class LockHandle implements AutoCloseable {
        private final long key;
        private final ReconLockRegistry registry;

        LockHandle(long key, ReconLockRegistry registry) {
            this.key = key;
            this.registry = registry;
        }

        @Override
        public void close() {
            registry.release(key);
        }
    }
}
