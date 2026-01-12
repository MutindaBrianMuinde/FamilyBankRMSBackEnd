package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Date;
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
    private Date processingDate;
    private String executedAt;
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

}

