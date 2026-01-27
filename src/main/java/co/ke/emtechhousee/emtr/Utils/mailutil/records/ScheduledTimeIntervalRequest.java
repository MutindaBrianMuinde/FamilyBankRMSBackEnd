package co.ke.emtechhousee.emtr.Utils.mailutil.records;

import java.time.LocalDate;
import java.util.List;

public record ScheduledTimeIntervalRequest(
        LocalDate dateFrom,
        LocalDate dateTo,
        List<String> fromEmails,
        List<String> fileNames,
        String downloadDir

) {
}
