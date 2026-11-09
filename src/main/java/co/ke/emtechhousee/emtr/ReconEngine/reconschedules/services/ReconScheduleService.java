package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.ScheduledReconRunner;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos.ReconScheduleRequest;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos.ReconScheduleResponse;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos.ScheduleRunResponse;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.*;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ReconSchedule;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.repositories.ReconScheduleRepository;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.repositories.ScheduleRunRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReconScheduleService {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int MAX_RECIPIENTS = 50;

    private final ReconScheduleRepository scheduleRepository;
    private final ScheduleRunRepository runRepository;
    private final ScheduleRunService runService;
    private final ModuleTypeRepo moduleTypeRepo;
    private final ModuleSessionRepository moduleSessionRepository;
    private final ReconHelperMethods helperMethods;
    private final NextRunCalculator calculator;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final ScheduledReconExecutor executor;
    private final ScheduledReconRunner runner;

    @Transactional
    public ReconScheduleResponse create(ReconScheduleRequest req) {
        if (req.moduleTypeId() == null) throw new ResourceValidationException("moduleTypeId is required");
        ModuleType moduleType = moduleTypeRepo.findById(req.moduleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Module type not found: " + req.moduleTypeId()));
        requireActive(moduleType);

        ModuleSession session = helperMethods.resolveAndValidateSession(moduleType, req.sessionId(), moduleSessionRepository);

        ReconSchedule s = new ReconSchedule();
        s.setModuleType(moduleType);
        s.setSession(session);
        apply(s, req, moduleType);
        s.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        s.setStatus(ScheduleStatus.ACTIVE);
        s.setNextRunAt(requireNextRun(s));
        return ReconScheduleResponse.from(scheduleRepository.save(s));
    }

    @Transactional
    public ReconScheduleResponse update(Long id, ReconScheduleRequest req) {
        ReconSchedule s = getOrThrow(id);
        Long currentSessionId = s.getSession() == null ? null : s.getSession().getId();
        if (!Objects.equals(req.moduleTypeId(), s.getModuleType().getId()) || !Objects.equals(req.sessionId(), currentSessionId)) {
            throw new ResourceValidationException("Module and session cannot be changed; create a new schedule instead");
        }
        apply(s, req, s.getModuleType());
        s.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());

        LocalDateTime next = requireNextRun(s);
        if (s.getStatus() == ScheduleStatus.PAUSED) {
            s.setNextRunAt(null);
        } else {
            if (s.getStatus() == ScheduleStatus.EXPIRED) requireActive(s.getModuleType());
            s.setNextRunAt(next);
            s.setStatus(ScheduleStatus.ACTIVE);
        }
        return ReconScheduleResponse.from(scheduleRepository.save(s));
    }

    @Transactional
    public ReconScheduleResponse pause(Long id) {
        ReconSchedule s = getOrThrow(id);
        if (s.getStatus() != ScheduleStatus.PAUSED) {
            s.setStatus(ScheduleStatus.PAUSED);
            s.setNextRunAt(null);
            s.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        }
        return ReconScheduleResponse.from(s);
    }

    @Transactional
    public ReconScheduleResponse resume(Long id) {
        ReconSchedule s = getOrThrow(id);
        if (s.getStatus() != ScheduleStatus.ACTIVE) {
            requireActive(s.getModuleType());
            s.setNextRunAt(requireNextRun(s));   // missed runs while paused are not replayed
            s.setStatus(ScheduleStatus.ACTIVE);
            s.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        }
        return ReconScheduleResponse.from(s);
    }

    @Transactional
    public void delete(Long id) {
        getOrThrow(id);
        if (runRepository.existsBySchedule_IdAndOutcome(id, RunOutcome.RUNNING)) {
            throw new ResourceValidationException("A run is in progress for this schedule; try again when it has finished");
        }
        runRepository.deleteByScheduleId(id);
        scheduleRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public ReconScheduleResponse get(Long id) {
        return ReconScheduleResponse.from(getOrThrow(id));
    }

    @Transactional(readOnly = true)
    public Page<ReconScheduleResponse> list(Long moduleTypeId, Pageable pageable) {
        Page<ReconSchedule> page = moduleTypeId == null
                ? scheduleRepository.findAll(pageable)
                : scheduleRepository.findByModuleType_Id(moduleTypeId, pageable);
        return page.map(ReconScheduleResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<ScheduleRunResponse> runs(Long scheduleId, Pageable pageable) {
        getOrThrow(scheduleId);
        return runRepository.findBySchedule_IdOrderByScheduledForDescAttemptDesc(scheduleId, pageable)
                .map(ScheduleRunResponse::from);
    }


    public Long runNow(Long scheduleId) {
        getOrThrowId(scheduleId);
        LocalDateTime slot = calculator.now().truncatedTo(ChronoUnit.SECONDS);
        Long runId = runService.createRun(scheduleId, slot, 1, RunTrigger.RUN_NOW, subsidiaryConfigImpl.getFullNameOrEmail());
        executor.submit(() -> runner.execute(runId));
        return runId;
    }

    public Long retryRun(Long runId) {
        Long newRunId = runService.createManualRetry(runId, subsidiaryConfigImpl.getFullNameOrEmail());
        executor.submit(() -> runner.execute(newRunId));
        return newRunId;
    }


    private void apply(ReconSchedule s, ReconScheduleRequest req, ModuleType moduleType) {
        ScheduleFrequency freq = required(req.frequency(), "frequency");
        s.setFrequency(freq);
        s.setTimeOfDay(required(req.timeOfDay(), "timeOfDay").truncatedTo(ChronoUnit.MINUTES));
        boolean skipWeekends = Boolean.TRUE.equals(req.skipWeekends());

        switch (freq) {
            case DAILY -> { s.setDaysOfWeek(null); s.setDayOfMonth(null); s.setLastDayOfMonth(false); }
            case WEEKLY -> {
                Set<DayOfWeek> days = req.daysOfWeek() == null ? Set.of() : req.daysOfWeek();
                if (days.isEmpty()) throw new ResourceValidationException("Select at least one day of the week");
                if (skipWeekends && days.stream().allMatch(d -> d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY)) {
                    throw new ResourceValidationException("The selected days are all weekend days, but weekends are set to be skipped");
                }
                s.setDaysOfWeek(days.stream().sorted().map(Enum::name).collect(Collectors.joining(",")));
                s.setDayOfMonth(null);
                s.setLastDayOfMonth(false);
            }
            case MONTHLY -> {
                boolean last = Boolean.TRUE.equals(req.lastDayOfMonth());
                Integer dom = req.dayOfMonth();
                if (last == (dom != null)) throw new ResourceValidationException("For monthly schedules provide either a day of the month or 'last day of month'");
                if (dom != null && (dom < 1 || dom > 31)) throw new ResourceValidationException("Day of month must be between 1 and 31");
                s.setLastDayOfMonth(last);
                s.setDayOfMonth(last ? null : dom);
                s.setDaysOfWeek(null);
            }
        }

        LocalDate today = calculator.now().toLocalDate();
        if (req.activeFrom() != null && req.activeUntil() != null && req.activeUntil().isBefore(req.activeFrom())) {
            throw new ResourceValidationException("Active-until date cannot be before active-from date");
        }
        if (req.activeUntil() != null && req.activeUntil().isBefore(today)) {
            throw new ResourceValidationException("Active-until date is in the past");
        }
        s.setActiveFrom(req.activeFrom());
        s.setActiveUntil(req.activeUntil());
        s.setSkipWeekends(skipWeekends);
        s.getSkipDates().clear();
        if (req.skipDates() != null) s.getSkipDates().addAll(req.skipDates());

        ReconDateMode mode = req.reconDateMode() != null ? req.reconDateMode()
                : (skipWeekends ? ReconDateMode.PREVIOUS_BUSINESS_DAY : ReconDateMode.PREVIOUS_DAY);
        validateAgainstGate(s, freq, mode, skipWeekends);

        if (mode == ReconDateMode.LAST_N_DAYS_RANGE) {
            Integer n = req.rangeDays();
            if (n == null || n < 1 || n > 31) throw new ResourceValidationException("Range must be between 1 and 31 days");
            if (!moduleType.getReconType().supportsDateRange()) {
                throw new ResourceValidationException("This module's recon type does not support date-range reconciliation");
            }
            s.setRangeDays(n);
        } else {
            s.setRangeDays(null);
        }
        s.setReconDateMode(mode);

        s.setOnFileMiss(req.onFileMiss() != null ? req.onFileMiss() : ProceedPolicy.FAIL);
        s.setOnDateMismatch(req.onDateMismatch() != null ? req.onDateMismatch() : ProceedPolicy.FAIL);

        s.getRecipientEmails().clear();
        s.getRecipientEmails().addAll(normalizeEmails(req.recipientEmails()));

        if (req.misfirePolicy() != null) s.setMisfirePolicy(req.misfirePolicy());
        s.setMisfireGraceMinutes(bounded(req.misfireGraceMinutes(), s.getMisfireGraceMinutes(), 0, 1440, "misfireGraceMinutes"));
        s.setMaxRetries(bounded(req.maxRetries(), s.getMaxRetries(), 0, 5, "maxRetries"));
        s.setRetryDelayMinutes(bounded(req.retryDelayMinutes(), s.getRetryDelayMinutes(), 1, 240, "retryDelayMinutes"));
    }

    private void validateAgainstGate(ReconSchedule s, ScheduleFrequency freq, ReconDateMode mode, boolean skipWeekends) {
        if (s.getSession() != null) {   // gate accepts the previous business day, weekends skipped
            boolean anySkipping = skipWeekends || !s.getSkipDates().isEmpty();
            if (mode == ReconDateMode.PREVIOUS_DAY && anySkipping) {
                throw new ResourceValidationException("Skipping weekends or dates with 'previous day' would leave days unreconciled; use 'previous business day'");
            }
            if (mode == ReconDateMode.PREVIOUS_BUSINESS_DAY && !skipWeekends) {
                throw new ResourceValidationException("'Previous business day' requires 'skip weekends'");
            }
        } else {                        // gate requires the previous calendar day to be completed
            if (skipWeekends) {
                throw new ResourceValidationException("This module reconciles every calendar day, so weekends cannot be skipped. Use the 'proceed on non-business days' option for missing weekend files");
            }
            if (mode == ReconDateMode.PREVIOUS_BUSINESS_DAY) {
                throw new ResourceValidationException("'Previous business day' is only available for modules with sessions");
            }
            if (freq != ScheduleFrequency.DAILY && mode != ReconDateMode.LAST_N_DAYS_RANGE) {
                throw new ResourceValidationException("This module needs a daily schedule, or a date-range schedule, so no day is left unreconciled");
            }
        }
    }

    private Set<String> normalizeEmails(Set<String> raw) {
        if (raw == null || raw.isEmpty()) throw new ResourceValidationException("Add at least one recipient email");
        Set<String> out = new LinkedHashSet<>();
        for (String e : raw) {
            String email = e == null ? "" : e.trim().toLowerCase();
            if (!EMAIL.matcher(email).matches()) throw new ResourceValidationException("Invalid email address: " + e);
            out.add(email);
        }
        if (out.size() > MAX_RECIPIENTS) throw new ResourceValidationException("A schedule can notify at most " + MAX_RECIPIENTS + " recipients");
        return out;
    }

    private LocalDateTime requireNextRun(ReconSchedule s) {
        return calculator.nextRun(s, calculator.now()).orElseThrow(() ->
                new ResourceValidationException("This schedule would never run within its active window. Check the dates and days selected"));
    }

    private void requireActive(ModuleType moduleType) {
        if (!Boolean.TRUE.equals(moduleType.getStatus())) {
            throw new ResourceValidationException("Activate reconciliation for this module first");
        }
    }

    private ReconSchedule getOrThrow(Long id) {
        return scheduleRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Recon schedule not found: " + id));
    }

    private void getOrThrowId(Long id) {
        if (!scheduleRepository.existsById(id)) throw new ResourceNotFoundException("Recon schedule not found: " + id);
    }

    private static <T> T required(T value, String field) {
        if (value == null) throw new ResourceValidationException(field + " is required");
        return value;
    }

    private static int bounded(Integer value, int current, int min, int max, String field) {
        if (value == null) return current;
        if (value < min || value > max) throw new ResourceValidationException(field + " must be between " + min + " and " + max);
        return value;
    }
}