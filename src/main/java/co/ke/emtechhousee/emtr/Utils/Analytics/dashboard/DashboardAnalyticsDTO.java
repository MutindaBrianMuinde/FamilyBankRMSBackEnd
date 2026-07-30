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

    // Summary counts
    private DashboardStatusSummary summary;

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
        private Long parentId; // For GLs, this would be moduleId; for modules, this would be subsidiaryId
    }
}
