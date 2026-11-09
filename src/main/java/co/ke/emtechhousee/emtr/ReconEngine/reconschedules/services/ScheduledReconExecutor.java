package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class ScheduledReconExecutor {

    private final ThreadPoolExecutor pool;

    public ScheduledReconExecutor(@Value("${scheduler.max-concurrent-runs:1}") int threads) {
        AtomicInteger n = new AtomicInteger();
        this.pool = new ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),                       // queued items are just run ids
                r -> new Thread(r, "scheduled-recon-" + n.incrementAndGet()));
    }

    public void submit(Runnable task) {
        pool.execute(task);
    }

    @PreDestroy
    void shutdown() {
        pool.shutdown();
    }
}