package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Lightweight in-memory lock registry keyed by "glId_yyyy-MM-dd".
 * - tryAcquire returns immediately (non-blocking). If lock not available, caller must fail fast.
 */
@Component
@Slf4j
public class ReconLockRegistry {

    private final ConcurrentHashMap<Long, ReentrantLock> locks = new ConcurrentHashMap<>();

    public boolean tryAcquire(Long key) {
        ReentrantLock lock = locks.computeIfAbsent(key, k -> new ReentrantLock());
        return lock.tryLock();
    }

    public void release(Long key) {
        ReentrantLock lock = locks.get(key);

        if (lock == null) {
            return;
        }

        if (!lock.isHeldByCurrentThread()) {
            log.warn("Attempt to release lock for key {} by non owner thread", key);
            return;
        }

        try {
            lock.unlock();
        } finally {
            if (!lock.isLocked() && !lock.hasQueuedThreads()) {
                locks.remove(key, lock);
            }
        }
    }

    public LockHandle acquire(long key) throws ResourceNotFoundException {
        if (!tryAcquire(key)) {
            throw new ResourceNotFoundException("Similar reconciliation process is running in memory. Wait...");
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
