package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.*;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ReconSchedule;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ScheduleRun;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.repositories.ReconScheduleRepository;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.repositories.ScheduleRunRepository;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ReconDateResolver.ReconTarget;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleRunService {

    public static final String NODE_ID = resolveNodeId();

    private static final Set<RunOutcome> RETRYABLE = EnumSet.of(RunOutcome.FAILED, RunOutcome.BUSY, RunOutcome.INTERRUPTED);
    private static final Set<RunOutcome> NOT_MANUALLY_RETRYABLE = EnumSet.of(RunOutcome.RUNNING, RunOutcome.COMPLETED, RunOutcome.SKIPPED_ALREADY_DONE, RunOutcome.SKIPPED_NON_WORKING_DAY);

    private final ScheduleRunRepository runRepository;
    private final ReconScheduleRepository scheduleRepository;
    private final ReconDateResolver resolver;
    private final NextRunCalculator calculator;

    public record RunContext(Long runId, Long scheduleId, Long moduleTypeId, String moduleName,
                             Long sessionId, String sessionName, ReconDateMode mode,
                             ProceedPolicy onFileMiss, ProceedPolicy onDateMismatch,
                             Set<LocalDate> skipDates, List<ReconTarget> targets) {}

    public record NotificationData(Long runId, Long moduleTypeId, String moduleName,
                                   Long sessionId, String sessionName, RunOutcome outcome,
                                   String message, int attempt, LocalDate reconDate,
                                   LocalDate rangeEnd, Set<String> recipients) {}

    @Transactional
    public Long createRun(Long scheduleId, LocalDateTime slot, int attempt, RunTrigger trigger, String triggeredBy) {
        ScheduleRun run = new ScheduleRun();
        run.setSchedule(scheduleRepository.getReferenceById(scheduleId));
        run.setScheduledFor(slot);
        run.setAttempt(attempt);
        run.setTriggerType(trigger);
        run.setTriggeredBy(triggeredBy);
        run.setNodeId(NODE_ID);
        run.setOutcome(RunOutcome.RUNNING);
        return runRepository.save(run).getId();
    }

    @Transactional
    public Long createManualRetry(Long runId, String triggeredBy) {
        ScheduleRun last = get(runId);
        if (NOT_MANUALLY_RETRYABLE.contains(last.getOutcome())) {
            throw new ResourceValidationException("Only failed runs can be retried");
        }
        Long scheduleId = last.getSchedule().getId();
        Integer max = runRepository.findMaxAttempt(scheduleId, last.getScheduledFor());
        if (max != null && max > last.getAttempt()) {
            throw new ResourceValidationException("A newer attempt already exists for this run");
        }
        last.setNextRetryAt(null);   // cancel any pending automatic retry
        return createRun(scheduleId, last.getScheduledFor(), last.getAttempt() + 1, RunTrigger.RETRY, triggeredBy);
    }

    @Transactional
    public RunContext start(Long runId) {
        ScheduleRun run = get(runId);
        ReconSchedule s = run.getSchedule();
        List<ReconTarget> targets = resolver.resolve(s, run.getScheduledFor().toLocalDate());

        run.setOutcome(RunOutcome.RUNNING);
        run.setStartedAt(calculator.now());
        run.setNodeId(NODE_ID);
        run.setReconDate(targets.getFirst().date());
        if (targets.size() > 1) {
            run.setRangeStart(targets.getFirst().date());
            run.setRangeEnd(targets.getLast().date());
        }
        ModuleSession session = s.getSession();
        return new RunContext(run.getId(), s.getId(), s.getModuleType().getId(), s.getModuleType().getModuleName(),
                session == null ? null : session.getId(), session == null ? null : session.getSessionName(),
                s.getReconDateMode(), s.getOnFileMiss(), s.getOnDateMismatch(),
                Set.copyOf(s.getSkipDates()), targets);
    }

    @Transactional
    public boolean finish(Long runId, RunOutcome outcome, String message) {
        return applyFinish(get(runId), outcome, message);
    }

    @Transactional
    public int recoverInterrupted() {
        List<ScheduleRun> stuck = runRepository.findByNodeIdAndOutcome(NODE_ID, RunOutcome.RUNNING);
        for (ScheduleRun r : stuck) {
            applyFinish(r, RunOutcome.INTERRUPTED, "The application stopped while this run was in progress");
        }
        return stuck.size();
    }

    @Transactional(readOnly = true)
    public NotificationData notificationData(Long runId) {
        ScheduleRun r = get(runId);
        ReconSchedule s = r.getSchedule();
        ModuleSession session = s.getSession();
        return new NotificationData(r.getId(), s.getModuleType().getId(), s.getModuleType().getModuleName(),
                session == null ? null : session.getId(), session == null ? null : session.getSessionName(),
                r.getOutcome(), r.getMessage(), r.getAttempt(), r.getReconDate(), r.getRangeEnd(),
                new TreeSet<>(s.getRecipientEmails()));
    }

    @Transactional
    public void markNotified(Long runId) {
        get(runId).setNotifiedAt(calculator.now());
    }

    private boolean applyFinish(ScheduleRun run, RunOutcome outcome, String message) {
        ReconSchedule s = run.getSchedule();
        LocalDateTime now = calculator.now();
        run.setOutcome(outcome);
        run.setFinishedAt(now);
        run.setMessage(message == null ? null : message.substring(0, Math.min(message.length(), 2000)));
        boolean willRetry = RETRYABLE.contains(outcome) && run.getAttempt() <= s.getMaxRetries();
        run.setNextRetryAt(willRetry ? now.plusMinutes(s.getRetryDelayMinutes()) : null);
        scheduleRepository.updateLastRunOutcome(s.getId(), outcome);
        return willRetry;
    }

    private ScheduleRun get(Long runId) {
        return runRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule run not found: " + runId));
    }

    private static String resolveNodeId() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown-node";
        }
    }
}