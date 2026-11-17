package co.ke.emtechhousee.emtr.ReconEngine.reconschedules;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.RangeHandler;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.ReconDateMode;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunOutcome;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ReconDateResolver;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ReconDateResolver.ReconTarget;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ReconScheduleNotifier;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ScheduleRunService;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ScheduleRunService.RunContext;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconciliationEngine;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.dto.FileMissChoiceException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledReconRunner {

    private static final String SYSTEM_PRINCIPAL = "SYSTEM_SCHEDULER";
    private static final int MAX_CATCH_UP_DAYS = 7;   // 0 disables catch-up

    private final ScheduleRunService runService;
    private final ReconDateResolver resolver;
    private final RangeHandler rangeHandler;
    private final ReconciliationEngine reconciliationEngine;
    private final ReconMgtService reconMgtService;
    private final ReconHelperMethods helperMethods;
    private final ReconScheduleNotifier notifier;
    private final EntityManagerFactory entityManagerFactory;

    private record StepResult(RunOutcome outcome, String message) {}

    public void execute(Long runId) {
        EntityManager em = entityManagerFactory.createEntityManager();
        TransactionSynchronizationManager.bindResource(entityManagerFactory, new EntityManagerHolder(em));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                SYSTEM_PRINCIPAL, null, List.of(new SimpleGrantedAuthority("ROLE_SYSTEM"))));
        try {
            runInternal(runId);
        } catch (Exception e) {
            log.error("Scheduled run {} crashed", runId, e);
            safeFinish(runId, RunOutcome.FAILED, rootMessage(e));
        } finally {
            SecurityContextHolder.clearContext();
            TransactionSynchronizationManager.unbindResource(entityManagerFactory);
            EntityManagerFactoryUtils.closeEntityManager(em);
        }
    }

    private void runInternal(Long runId) {
        RunContext ctx = runService.start(runId);
        RunOutcome outcome = RunOutcome.SKIPPED_ALREADY_DONE;
        String message = "All dates were already reconciled";
        List<String> done = new ArrayList<>();

        for (ReconTarget target : withBacklog(ctx, ctx.targets())) {
            if (alreadyCompleted(ctx, target.date())) continue;

            StepResult step = runOne(ctx, target);
            if (step.outcome() != RunOutcome.COMPLETED) {
                outcome = step.outcome();
                message = "Recon date " + target.date() + ": " + step.message()
                        + (done.isEmpty() ? "" : " (reconciled before this: " + String.join(", ", done) + ")");
                break;   // sequential: never go past a failed date
            }
            done.add(target.date().toString());
            outcome = RunOutcome.COMPLETED;
            message = "Reconciled " + String.join(", ", done);
        }

        boolean willRetry = runService.finish(runId, outcome, message);
        if (!willRetry) notifier.notifyRun(runId);
    }

    private StepResult runOne(RunContext ctx, ReconTarget target) {
        boolean proceedOnFileMiss = ctx.onFileMiss().proceeds(target.nonBusinessDay());
        boolean proceedOnDateMismatch = ctx.onDateMismatch().proceeds(target.nonBusinessDay());
        try {
            ResponseEntity<?> response = rangeHandler.executeDate(ctx.moduleTypeId(), target.date().toString(),
                    ctx.sessionId(), proceedOnFileMiss, proceedOnDateMismatch);
            int status = response.getStatusCode().value();
            String engineMessage = messageOf(response.getBody());

            if (status == 202) {
                cancelParked(ctx.moduleTypeId());
                return new StepResult(RunOutcome.DATE_MISMATCH, engineMessage);
            }
            if (status == 200) return new StepResult(RunOutcome.COMPLETED, engineMessage);
            return new StepResult(RunOutcome.BLOCKED_BY_PRECONDITION, engineMessage);

        } catch (Exception e) {
            FileMissChoiceException missing = findCause(e, FileMissChoiceException.class);
            if (missing != null) {
                String files = missing.getMissingFiles().stream()
                        .map(m -> m.fileName() + " (" + m.glName() + ")")
                        .collect(Collectors.joining("; "));
                return new StepResult(RunOutcome.FILE_MISSING, "Missing files: " + files);
            }
            if (isBusy(e)) return new StepResult(RunOutcome.BUSY, rootMessage(e));
            log.error("Scheduled recon failed for module {} on {}", ctx.moduleTypeId(), target.date(), e);
            return new StepResult(RunOutcome.FAILED, rootMessage(e));
        }
    }


    private List<ReconTarget> withBacklog(RunContext ctx, List<ReconTarget> targets) {
        if (MAX_CATCH_UP_DAYS <= 0 || ctx.sessionId() != null
                || ctx.mode() == ReconDateMode.LAST_N_DAYS_RANGE || targets.size() != 1) {
            return targets;
        }
        LocalDate first = targets.getFirst().date();
        Deque<LocalDate> missing = new ArrayDeque<>();
        for (int i = 1; i <= MAX_CATCH_UP_DAYS; i++) {
            LocalDate d = first.minusDays(i);
            if (alreadyCompleted(ctx, d)) {
                if (missing.isEmpty()) return targets;
                List<ReconTarget> out = new ArrayList<>();
                for (LocalDate m : missing) out.add(resolver.target(ctx.skipDates(), m));
                out.addAll(targets);
                return out;
            }
            missing.addFirst(d);
        }
        return targets;
    }

    private boolean alreadyCompleted(RunContext ctx, LocalDate date) {
        try {
            Date reconDate = helperMethods.parseReconDate(date.toString());
            return reconMgtService.getReconMgtStatus(ctx.moduleTypeId(), reconDate, ctx.sessionId()) == ReconMgtStatus.COMPLETED;
        } catch (Exception e) {
            log.warn("Could not read recon status for module {} on {}", ctx.moduleTypeId(), date, e);
            return false;
        }
    }

    private void cancelParked(Long moduleTypeId) {
        try {
            reconciliationEngine.resumeReconciliation(moduleTypeId, false);
        } catch (Exception e) {
            log.error("Could not cancel the parked reconciliation for module {}", moduleTypeId, e);
        }
    }

    private void safeFinish(Long runId, RunOutcome outcome, String message) {
        try {
            boolean willRetry = runService.finish(runId, outcome, message);
            if (!willRetry) notifier.notifyRun(runId);
        } catch (Exception e) {
            log.error("Could not record the outcome of scheduled run {}", runId, e);
        }
    }

    private static String messageOf(Object body) {
        if (body instanceof EntityResponse<?> er && er.getMessage() != null) return er.getMessage();
        if (body instanceof Map<?, ?> m && m.get("message") != null) return String.valueOf(m.get("message"));
        return "No message returned by the reconciliation engine";
    }


    private static boolean isBusy(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if ("ReconBusyException".equals(c.getClass().getSimpleName())) return true;
        }
        return false;
    }

    private static <T extends Throwable> T findCause(Throwable t, Class<T> type) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (type.isInstance(c)) return type.cast(c);
        }
        return null;
    }

    private static String rootMessage(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
    }
}