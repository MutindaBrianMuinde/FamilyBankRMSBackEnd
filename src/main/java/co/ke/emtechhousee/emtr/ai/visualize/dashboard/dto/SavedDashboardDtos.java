package co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto;

import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardSpecDtos.DashboardSpec;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTOs for the saved-dashboards CRUD API ({@code /api/v1/ai/dashboards}). Field names/shapes mirror the
 * frontend {@code saved-dashboard.types.ts}; responses are wrapped in the standard {@code ApiResponse}
 * envelope by the controller (the frontend {@code AiDashboardService} unwraps {@code res.result}).
 */
public final class SavedDashboardDtos {

    private SavedDashboardDtos() {}

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SaveDashboardRequest {
        private String name;
        private String description;
        private DashboardSpec spec;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateDashboardRequest {
        private String name;
        private String description;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FavouriteRequest {
        private boolean favourite;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SavedDashboardDto {
        private String id;
        private String userId;
        private String name;
        private String description;
        private DashboardSpec spec;
        private String createdAt;
        private String updatedAt;
        private String lastRunAt;
        private boolean favourite;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SavedDashboardListResponse {
        private List<SavedDashboardDto> dashboards;
        private long totalCount;
    }
}
