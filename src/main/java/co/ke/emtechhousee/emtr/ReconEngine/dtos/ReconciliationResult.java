package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ReconciliationResult {

    private Long glMaintenanceId;
    private String glName;
    private String processingDate;
    private String executedAt;
    private String status;
    private int totalCoreRecords;
    private int totalThirdPartyRecords;
    private int matchedCount;
    private int exceptionCount;
    private double matchRatePercentage;
    private String summaryMessage;
    private boolean requiresManualReview;
    private List<MatchedPair> matchedPairs;
    private List<ExceptionRecord> exceptions;
    private Map<String, List<Integer>> duplicateCoreIndices;
    private Map<String, List<Integer>> duplicateThirdPartyIndices;

    public static ReconciliationResult success(GlMaintenance gl, String date, String executedAt, int core, int tp, int matched, int exceptions, List<MatchedPair> pairs, List<ExceptionRecord> exList, Map<String, List<Integer>> coreDuplicates, Map<String, List<Integer>> thirdPartyDuplicates) {
        double rate = core == 0 ? 0.0 : (matched * 100.0 / core);
        return ReconciliationResult.builder()
                .glMaintenanceId(gl.getId())
                .glName(gl.getGlName())
                .processingDate(date)
                .executedAt(executedAt)
                .status(exceptions == 0 ? "SUCCESS" : "PARTIAL")
                .totalCoreRecords(core)
                .totalThirdPartyRecords(tp)
                .matchedCount(matched)
                .exceptionCount(exceptions)
                .matchRatePercentage(round(rate, 2))
                .summaryMessage(matched + " matched, " + exceptions + " exceptions")
                .requiresManualReview(exceptions > 0)
                .matchedPairs(pairs)
                .exceptions(exList)
                .duplicateCoreIndices(coreDuplicates)
                .duplicateThirdPartyIndices(thirdPartyDuplicates)
                .build();
    }

    public static ReconciliationResult noDataFound(Long glId, String glName, String date) {
        return ReconciliationResult.builder()
                .glMaintenanceId(glId)
                .glName(glName)
                .processingDate(date)
                .executedAt(now())
                .status("NO_DATA")
                .summaryMessage("No records found for reconciliation")
                .requiresManualReview(false)
                .build();
    }

    public static ReconciliationResult glNotEligible(Long glId, String date) {
        return ReconciliationResult.builder()
                .glMaintenanceId(glId)
                .processingDate(date)
                .executedAt(now())
                .status("INVALID_GL")
                .summaryMessage("GL not found or inactive")
                .build();
    }

    public static ReconciliationResult skippedNotReconGl(Long glId, String glName, String date) {
        return ReconciliationResult.builder()
                .glMaintenanceId(glId)
                .glName(glName)
                .processingDate(date)
                .executedAt(now())
                .status("SKIPPED")
                .summaryMessage("GL is not configured for reconciliation")
                .build();
    }

    public static ReconciliationResult noRulesConfigured(GlMaintenance gl, String date, String executedAt) {
        return ReconciliationResult.builder()
                .glMaintenanceId(gl.getId())
                .glName(gl.getGlName())
                .processingDate(date)
                .executedAt(executedAt)
                .status("NO_RULES")
                .summaryMessage("No active matching rules configured")
                .requiresManualReview(true)
                .build();
    }

    public static ReconciliationResult systemError(Long glId, String date, String error) {
        return ReconciliationResult.builder()
                .glMaintenanceId(glId)
                .processingDate(date)
                .executedAt(now())
                .status("ERROR")
                .summaryMessage("System error: " + error)
                .requiresManualReview(true)
                .build();
    }

    private static double round(double value, int places) {
        return BigDecimal.valueOf(value).setScale(places, BigDecimal.ROUND_HALF_UP).doubleValue();
    }

    private static String now() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date());
    }
}

