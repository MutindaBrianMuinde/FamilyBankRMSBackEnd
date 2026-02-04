package co.ke.emtechhousee.emtr.Utils.mailutil.records;

import java.time.LocalDate;

public record ScheduledTimeIntervalRequest(
        String email,
        LocalDate dateFrom,
        LocalDate dateTo
) {
}
