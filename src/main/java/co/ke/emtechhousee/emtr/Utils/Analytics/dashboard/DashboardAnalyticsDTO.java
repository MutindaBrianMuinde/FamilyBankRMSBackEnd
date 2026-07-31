package co.ke.emtechhousee.emtr.Utils.Analytics.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardAnalyticsDTO {

    private String userEmail;
    private String reconDate;
    private String startDate;
    private String endDate;

    // Overall summary counts
    private DashboardStatusSummary summary;

    // Per-module summaries
    private List<ModuleSummary> moduleSummaries;

    // Daily breakdown for graph (only populated when date range is provided)
    private List<DailyAnalytics> dailyAnalytics;

    // Available filters for the user
    private List<FilterOption> availableSubsidiaries;
    private List<FilterOption> availableModules;
    private List<FilterOption> availableGlAccounts;
    private List<String> availableReconDates;

    // Applied filters
    private Long subsidiaryId;
    private Long moduleId;
    private Long glAccountId;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DashboardStatusSummary {
        private StatusCount matched;
        private StatusCount exception;
        private StatusCount autoReversal;
        private long totalCount;
        private BigDecimal totalAmount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StatusCount {
        private long count;
        private BigDecimal amount;
        private String percentage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FilterOption {
        private Long id;
        private String name;
        private String code;
        private Long parentId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ModuleSummary {
        private Long moduleId;
        private String moduleName;
        private String moduleCode;
        private Long subsidiaryId;
        private DashboardStatusSummary summary;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyAnalytics {
        private String date;
        private long matchedCount;
        private BigDecimal matchedAmount;
        private long exceptionCount;
        private BigDecimal exceptionAmount;
        private long autoReversalCount;
        private BigDecimal autoReversalAmount;
        private long totalCount;
        private BigDecimal totalAmount;
    }
}
