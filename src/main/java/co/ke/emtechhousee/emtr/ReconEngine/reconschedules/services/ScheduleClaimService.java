package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.MisfirePolicy;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunTrigger;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.ScheduleStatus;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ReconSchedule;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ScheduleRun;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.repositories.ReconScheduleRepository;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.repositories.ScheduleRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleClaimService {

    private final ReconScheduleRepository scheduleRepository;
    private final ScheduleRunRepository runRepository;
    private final ScheduleRunService runService;
    private final NextRunCalculator calculator;

    @Transactional
    public List<Long> claimDueRuns(int max) {
        LocalDateTime now = calculator.now();
        List<Long> runIds = new ArrayList<>();

        for (ReconSchedule s : scheduleRepository.findDue(ScheduleStatus.ACTIVE, now, PageRequest.of(0, max))) {
            LocalDateTime slot = s.getNextRunAt();
            boolean late = slot.plusMinutes(s.getMisfireGraceMinutes()).isBefore(now);
            boolean skip = late && s.getMisfirePolicy() == MisfirePolicy.SKIP;

           ///// RUN_ONCE: next slot is computed from THIS slot, so every missed slot runs once, oldest first.
            ///// SKIP: late slots are dropped and the schedule jumps to the first slot after now.
            Optional<LocalDateTime> following = calculator.nextRun(s, skip ? now : slot);
            if (following.isPresent()) {
                s.setNextRunAt(following.get());
            } else {
                s.setNextRunAt(null);
                s.setStatus(ScheduleStatus.EXPIRED);
            }

            if (skip) {
                log.warn("Schedule {} slot {} skipped: more than {} minutes late", s.getId(), slot, s.getMisfireGraceMinutes());
                continue;
            }
            runIds.add(runService.createRun(s.getId(), slot, 1, RunTrigger.SCHEDULED, "SYSTEM"));
            s.setLastRunAt(now);
        }

        for (ScheduleRun failed : runRepository.findRetryDue(now, PageRequest.of(0, max))) {
            failed.setNextRetryAt(null);
            runIds.add(runService.createRun(failed.getSchedule().getId(), failed.getScheduledFor(),
                    failed.getAttempt() + 1, RunTrigger.RETRY, "SYSTEM"));
        }
        return runIds;
    }
}