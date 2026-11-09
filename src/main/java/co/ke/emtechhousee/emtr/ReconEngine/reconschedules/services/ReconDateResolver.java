package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models.ReconSchedule;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class ReconDateResolver {

    private static final int MAX_LOOKBACK_DAYS = 60;

    public record ReconTarget(LocalDate date, boolean nonBusinessDay) {}

    public List<ReconTarget> resolve(ReconSchedule s, LocalDate fireDate) {
        Set<LocalDate> skip = s.getSkipDates();
        List<LocalDate> dates = switch (s.getReconDateMode()) {
            case TODAY -> List.of(fireDate);
            case PREVIOUS_DAY -> List.of(fireDate.minusDays(1));
            case PREVIOUS_BUSINESS_DAY -> List.of(previousBusinessDay(skip, fireDate));
            case LAST_N_DAYS_RANGE -> lastNDays(s.getRangeDays(), fireDate);
        };
        List<ReconTarget> out = new ArrayList<>(dates.size());
        for (LocalDate d : dates) out.add(target(skip, d));
        return out;
    }

    public ReconTarget target(Set<LocalDate> skipDates, LocalDate d) {
        return new ReconTarget(d, isNonBusinessDay(skipDates, d));
    }

    public boolean isNonBusinessDay(Set<LocalDate> skipDates, LocalDate d) {
        DayOfWeek dow = d.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY || skipDates.contains(d);
    }

    private LocalDate previousBusinessDay(Set<LocalDate> skip, LocalDate fireDate) {
        LocalDate d = fireDate.minusDays(1);
        for (int i = 0; i < MAX_LOOKBACK_DAYS && isNonBusinessDay(skip, d); i++) d = d.minusDays(1);
        if (isNonBusinessDay(skip, d)) throw new IllegalStateException("No business day within " + MAX_LOOKBACK_DAYS + " days before " + fireDate);
        return d;
    }

    private List<LocalDate> lastNDays(Integer rangeDays, LocalDate fireDate) {
        int n = rangeDays == null ? 1 : rangeDays;
        List<LocalDate> dates = new ArrayList<>(n);
        for (int i = n; i >= 1; i--) dates.add(fireDate.minusDays(i));
        return dates;
    }
}