package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;


import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ReconSchedule;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class NextRunCalculator {
    private static final int MAX_SCAN_DAYS = 800;
    private static final int MAX_SCAN_MONTHS = 30;

    private final SchedulerProperties properties;

    public LocalDateTime now() {
        return LocalDateTime.now(properties.zone());
    }

    public Optional<LocalDateTime> nextRun(ReconSchedule s, LocalDateTime after) {
        LocalDateTime next = switch (s.getFrequency()) {
            case DAILY -> scanDays(s, after, d -> true);
            case WEEKLY -> {
                Set<DayOfWeek> days = parseDays(s.getDaysOfWeek());
                yield scanDays(s, after, d -> days.contains(d.getDayOfWeek()));
            }
            case MONTHLY -> scanMonths(s, after);
        };
        if (next == null) return Optional.empty();
        if (s.getActiveUntil() != null && next.toLocalDate().isAfter(s.getActiveUntil())) {
            return Optional.empty();
        }
        return Optional.of(next);
    }

    private LocalDateTime scanDays(ReconSchedule s, LocalDateTime after, Predicate<LocalDate> matches) {
        LocalDate from = after.toLocalDate();
        if (s.getActiveFrom() != null && s.getActiveFrom().isAfter(from)) from = s.getActiveFrom();

        for (int i = 0; i < MAX_SCAN_DAYS; i++) {
            LocalDate d = from.plusDays(i);
            if (!matches.test(d) || isSkipped(s, d)) continue;
            LocalDateTime candidate = d.atTime(s.getTimeOfDay());
            if (candidate.isAfter(after)) return candidate;
        }
        return null;
    }

    private LocalDateTime scanMonths(ReconSchedule s, LocalDateTime after) {
        YearMonth month = YearMonth.from(after).minusMonths(1);
        for (int i = 0; i < MAX_SCAN_MONTHS; i++, month = month.plusMonths(1)) {
            LocalDate target = s.isLastDayOfMonth()
                    ? month.atEndOfMonth()
                    : month.atDay(Math.min(s.getDayOfMonth(), month.lengthOfMonth()));
            LocalDate fire = rollPastSkipped(s, target);
            if (fire == null) continue;
            if (s.getActiveFrom() != null && fire.isBefore(s.getActiveFrom())) continue;
            LocalDateTime candidate = fire.atTime(s.getTimeOfDay());
            if (candidate.isAfter(after)) return candidate;
        }
        return null;
    }

    private LocalDate rollPastSkipped(ReconSchedule s, LocalDate date) {
        LocalDate d = date;
        for (int i = 0; i < 31 && isSkipped(s, d); i++) d = d.plusDays(1);
        return isSkipped(s, d) ? null : d;
    }

    private boolean isSkipped(ReconSchedule s, LocalDate d) {
        if (s.getSession() == null) return false;   // sequential modules fire every day; skipDates only drive ProceedPolicy
        DayOfWeek dow = d.getDayOfWeek();
        boolean weekend = dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
        return (s.isSkipWeekends() && weekend) || s.getSkipDates().contains(d);
    }

    public static Set<DayOfWeek> parseDays(String csv) {
        if (csv == null || csv.isBlank()) return EnumSet.noneOf(DayOfWeek.class);
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(x -> !x.isEmpty())
                .map(x -> DayOfWeek.valueOf(x.toUpperCase()))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(DayOfWeek.class)));
    }
}
