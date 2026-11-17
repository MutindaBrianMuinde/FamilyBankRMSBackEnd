package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.ScheduledReconRunner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReconScheduleTick {

    private static final int MAX_CLAIMS_PER_TICK = 20;

    private final ScheduleClaimService claimService;
    private final ScheduleRunService runService;
    private final ScheduledReconRunner runner;
    private final ScheduledReconExecutor executor;

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        try {
            int n = runService.recoverInterrupted();
            if (n > 0) log.warn("Marked {} interrupted scheduled run(s) from the previous shutdown", n);
        } catch (Exception e) {
            log.error("Could not recover interrupted scheduled runs", e);
        }
    }

    @Scheduled(fixedDelayString = "${scheduler.tick-millis:60000}",
            initialDelayString = "${scheduler.tick-initial-delay-millis:30000}")
    public void tick() {
        try {
            for (Long runId : claimService.claimDueRuns(MAX_CLAIMS_PER_TICK)) {
                executor.submit(() -> runner.execute(runId));
            }
        } catch (Exception e) {
            log.error("Schedule tick failed", e);
        }
    }
}