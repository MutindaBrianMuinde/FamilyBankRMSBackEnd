package co.ke.emtechhousee.emtr.ReconEngine.services;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Lightweight in-memory lock registry keyed by "glId_yyyy-MM-dd".
 * - tryAcquire returns immediately (non-blocking). If lock not available, caller must fail fast.
 * - This is per JVM only.
 */
@Component
public class ReconLockRegistry {

    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public boolean tryAcquire(String key) {
        ReentrantLock lock = locks.computeIfAbsent(key, k -> new ReentrantLock());
        boolean acquired = lock.tryLock();
        if(!acquired) {
            return false;
        }
        return true;
    }
     public void release(String key) {
        ReentrantLock lock = locks.get(key);
        if (lock == null) {
            return;
        }
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } finally {
            if(!lock.isLocked() && !lock.hasQueuedThreads()) {
                locks.remove(key, lock);
            }
        }
     }
}
