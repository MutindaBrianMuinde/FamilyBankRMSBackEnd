package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import co.ke.emtechhousee.emtr.ReconEngine.services.ReconciliationEngine;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ReconciliationResult {

    private Long glMaintenanceId;
    private String glName;
    private Long moduleTypeId;
    private String processingDate;
    private String executedAt;
    private String status;
    private int totalCoreRecords;
    private int totalThirdPartyRecords;
    private int matchedCount;
    private int exceptionCount;
    private int glsProcessed;
    private double matchRatePercentage;

    private String summaryMessage;
    private boolean requiresManualReview;
    private List<MatchedPair> matchedPairs;
    private List<ExceptionRecord> exceptions;
    private List<ExceptionRecord> coreExceptions;
    private List<ExceptionRecord> thirdPartyExceptions;
    private Map<String, List<Integer>> duplicateCoreIndices;
    private Map<String, List<Integer>> duplicateThirdPartyIndices;
    private List<ReconciliationResult> individualGLResults;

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
                .matchRatePercentage(round(rate))
                .summaryMessage(String.format("GL %s: %d matched, %d exceptions", gl.getGlName(), matched, exceptions))
                .requiresManualReview(exceptions > 0)
                .matchedPairs(pairs)
                .exceptions(exList)
                .duplicateCoreIndices(coreDuplicates)
                .duplicateThirdPartyIndices(thirdPartyDuplicates)
                .build();
    }

    public static ReconciliationResult moduleSuccess(Long moduleTypeId, String date, String executedAt, int glsProcessed, int totalCore, int totalThirdParty, int totalMatched, int totalExceptions, List<MatchedPair> allMatchedPairs, List<ExceptionRecord> coreExceptions, List<ExceptionRecord> thirdPartyExceptions, Map<String, List<Integer>> allCoreDuplicates, Map<String, List<Integer>> allThirdPartyDuplicates, List<ReconciliationResult> individualGLResults) {
        double rate = totalCore == 0 ? 0.0 : (totalMatched * 100.0 / totalCore);
        return ReconciliationResult.builder()
                .moduleTypeId(moduleTypeId)
                .processingDate(date)
                .executedAt(executedAt)
                .status(totalExceptions == 0 ? "MODULE_SUCCESS" : "MODULE_PARTIAL")
                .totalCoreRecords(totalCore)
                .totalThirdPartyRecords(totalThirdParty)
                .matchedCount(totalMatched)
                .exceptionCount(totalExceptions)
                .glsProcessed(glsProcessed)
                .matchRatePercentage(round(rate))
                .summaryMessage(String.format("Processed %d GLs: %d matched, %d exceptions", glsProcessed, totalMatched, totalExceptions))
                .requiresManualReview(totalExceptions>0)
                .matchedPairs(allMatchedPairs)
                .coreExceptions(coreExceptions)
                .thirdPartyExceptions(thirdPartyExceptions)
                .duplicateCoreIndices(allCoreDuplicates)
                .duplicateThirdPartyIndices(allThirdPartyDuplicates)
                .individualGLResults(individualGLResults)
                .build();
    }

    public static ReconciliationResult noGlsUnderModule(Long moduleTypeId, String date) {
        return ReconciliationResult.builder()
                .moduleTypeId(moduleTypeId)
                .processingDate(date)
                .executedAt(now())
                .status("NO_GLs")
                .summaryMessage("No active reconciliation GLs found for this module")
                .requiresManualReview(true)
                .build();
    }

    public static ReconciliationResult glReconciliationFailed(GlMaintenance gl, String date, String error) {
        return ReconciliationResult.builder()
                .glMaintenanceId(gl.getId())
                .glName(gl.getGlName())
                .processingDate(date)
                .executedAt(now())
                .status("GL_FAILED")
                .summaryMessage("GL reconciliation failed: " + error)
                .requiresManualReview(true)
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

    public static ReconciliationResult noDataFound(Long moduleTypeId, String date) {
        return ReconciliationResult.builder()
                .moduleTypeId(moduleTypeId)
                .processingDate(date)
                .executedAt(now())
                .status("NO_DATA")
                .summaryMessage("No records found for module reconciliation")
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

    public static ReconciliationResult noRulesConfigured(Long moduleTypeId, String date, String executedAt) {
        return ReconciliationResult.builder()
                .moduleTypeId(moduleTypeId)
                .processingDate(date)
                .executedAt(executedAt)
                .status("NO_RULES")
                .summaryMessage("No active matching rules configured for module")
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

    private static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static String now() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date());
    }

    public static ReconciliationResult fromGlStatistics(GlMaintenance gl, ReconciliationEngine.GlStatistics stats, String date) {
        return ReconciliationResult.builder()
                .glMaintenanceId(gl.getId())
                .glName(gl.getGlName())
                .processingDate(date)
                .executedAt(now())
                .status(stats.getExceptions() == 0 ? "SUCCESS" : "PARTIAL")
                .matchedCount(stats.getMatches())
                .exceptionCount(stats.getExceptions())
                .summaryMessage(String.format("GL %s: %d matched, %d exceptions", gl.getGlName(), stats.getMatches(), stats.getExceptions()))
                .requiresManualReview(stats.getExceptions() > 0)
                .build();
    }

    public static ReconciliationResult alreadyReconciled(GlMaintenance glMaintenance, String date, String error) {
        return ReconciliationResult.builder()
                .glMaintenanceId(glMaintenance.getId())
                .glName(glMaintenance.getGlName())
                .processingDate(date)
                .summaryMessage(error)
                .build();
    }

}

