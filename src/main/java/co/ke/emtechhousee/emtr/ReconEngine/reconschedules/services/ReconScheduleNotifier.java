package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunOutcome;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ReconRunSummaryService.ReconRunSummary;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ScheduleRunService.NotificationData;
import co.ke.emtechhousee.emtr.Summary.Service.SummaryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReconScheduleNotifier {

    private static final String TABLE = "<table border='1' cellpadding='6' style='border-collapse:collapse'>";

    private final ScheduleRunService runService;
    private final ReconRunSummaryService summaryService;
    private final ReconScheduleMailSender mailSender;
    private final SummaryService excelService;

    public void notifyRun(Long runId) {
        try {
            NotificationData d = runService.notificationData(runId);
            if (d.recipients().isEmpty()) return;
            switch (d.outcome()) {
                case COMPLETED -> notifyCompleted(d);
                case FILE_MISSING, DATE_MISMATCH, BLOCKED_BY_PRECONDITION, FAILED, BUSY, INTERRUPTED -> notifyFailure(d);
                default -> { }   // skipped or running: nothing to report
            }
        } catch (Exception e) {
            log.error("Could not send notification for scheduled run {}", runId, e);
        }
    }

    private void notifyCompleted(NotificationData d) {
        LocalDate date = d.rangeEnd() != null ? d.rangeEnd() : d.reconDate();
        ReconRunSummary summary = summaryService.summarise(d.moduleTypeId(), d.sessionId(), date);

        // Build simplified email body with counts only
        StringBuilder h = new StringBuilder();
        h.append("<p>The scheduled reconciliation for <b>").append(esc(title(d))).append("</b> on <b>")
                .append(date).append("</b> has completed.</p>");

        h.append(TABLE).append("<tr><th>Metric</th><th>Count</th></tr>");
        h.append("<tr><td>New Outstanding Items</td><td>").append(summary.newOutstandings()).append("</td></tr>");
        h.append("<tr><td>Items Resolved Today</td><td>").append(summary.resolvedToday()).append("</td></tr>");
        h.append("</table>");
        h.append("<p>Please find the detailed summary attached.</p>");

        // Generate the summary Excel attachment
        byte[] excelBytes = generateSummaryExcel(d, date);
        String fileName = "Summary_" + date.format(DateTimeFormatter.ofPattern("yyyyMMdd")) + "_"
                + esc(title(d)).replace(" ", "_") + ".xlsx";

        // Send with attachment
        d.recipients().forEach(to -> mailSender.sendWithAttachment(to,
                "Reconciliation Report: " + title(d) + " (" + date + ")",
                h.toString(), excelBytes, fileName));
        runService.markNotified(d.runId());
        log.info("Sent reconciliation notification with summary attachment for run {}", d.runId());
    }

    private byte[] generateSummaryExcel(NotificationData d, LocalDate date) {
        try {
            java.util.Date reconDate = java.sql.Date.valueOf(date);
            return excelService.generateSummaryExcel(
                    reconDate, d.moduleTypeId(), d.moduleName(), d.sessionId(), null);
        } catch (Exception e) {
            log.error("Could not generate summary Excel for module {} on {}", d.moduleTypeId(), date, e);
            return null;
        }
    }

    private void notifyFailure(NotificationData d) {
        String h = "<p>The scheduled reconciliation for <b>" + esc(title(d)) + "</b> did not complete.</p>"
                + "<p><b>Result:</b> " + d.outcome() + (d.attempt() > 1 ? " (after " + d.attempt() + " attempts)" : "") + "</p>"
                + "<p><b>Details:</b> " + esc(d.message()) + "</p>"
                + "<p>" + advice(d.outcome()) + "</p>";
        d.recipients().forEach(to -> mailSender.send(to, "Scheduled reconciliation failed: " + title(d), h));
        runService.markNotified(d.runId());
    }

    private static String advice(RunOutcome outcome) {
        return switch (outcome) {
            case FILE_MISSING -> "One or more input files were not found. Restore them, then retry the run from the schedule's run history.";
            case DATE_MISMATCH -> "Transaction dates in the loaded files do not match the reconciliation date. Check the files, then retry the run.";
            case BLOCKED_BY_PRECONDITION -> "The reconciliation could not start because a precondition failed, for example an earlier date is not reconciled yet. Resolve it, then retry the run.";
            case BUSY -> "Another reconciliation for this module was in progress and all retries were used. Retry once it has finished.";
            case INTERRUPTED -> "The application restarted while this run was in progress. Retry the run.";
            default -> "The reconciliation failed with an unexpected error. Check the details above, then retry the run.";
        };
    }

    private static String title(NotificationData d) {
        return d.moduleName() + (d.sessionName() != null ? " / " + d.sessionName() : "");
    }

    private static String esc(String s) {
        return s == null ? "" : HtmlUtils.htmlEscape(s);
    }
}