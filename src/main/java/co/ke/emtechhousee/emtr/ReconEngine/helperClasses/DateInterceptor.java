package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

@Component
@Slf4j
public class DateInterceptor {
    private final ReconHelperMethods reconHelperMethods;

    public DateInterceptor(ReconHelperMethods reconHelperMethods) {
        this.reconHelperMethods = reconHelperMethods;
    }

    public boolean verify(ModuleType moduleType, List<Transactions> records, Date reconDate) {
        if (Boolean.TRUE.equals(moduleType.getHasSessions()) || records == null || records.isEmpty()) {
            return false;
        }

        List<Transactions> newRecords = records.stream()
                .filter(t -> !t.isCarriedForward())
                .toList();

        if (newRecords.isEmpty()) {
            return false;
        }

        LocalDate expected = toLocalDate(reconDate);
        if (expected == null) {
            return false;
        }

        boolean hasMatchingDate = newRecords.stream()
                .map(Transactions::getTranDate)
                .map(this::toLocalDate)
                .filter(java.util.Objects::nonNull)
                .anyMatch(expected::equals);

        // A mismatch requires every new record to lack the requested recon date.
        return !hasMatchingDate;
    }

    private LocalDate toLocalDate(Object value) {
        if (value == null) return null;
        try {
            switch (value) {
                case java.sql.Date sqlDate -> {
                    return sqlDate.toLocalDate();
                }
                case Date date -> {
                    return date.toInstant().atZone(ZoneId.of("Africa/Nairobi")).toLocalDate();
                }
                case LocalDate ld -> {
                    return ld;
                }
                case LocalDateTime ldt -> {
                    return ldt.toLocalDate();
                }
                case String s -> {
                    Date parsed = reconHelperMethods.stringToDate(s.trim());
                    return parsed == null ? null : parsed.toInstant().atZone(ZoneId.of("Africa/Nairobi")).toLocalDate();
                }
                default -> {
                }
            }
        } catch (Exception e) {
            log.warn("DateInterceptor: could not parse date value '{}': {}", value, e.getMessage());
        }
        return null;
    }
}
