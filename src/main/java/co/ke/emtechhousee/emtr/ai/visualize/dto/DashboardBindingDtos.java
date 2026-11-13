package co.ke.emtechhousee.emtr.ai.visualize.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * DTOs for the dashboard binding-execution endpoint ({@code POST /api/v1/ai/dashboard/execute-bindings}).
 *
 * <p>Shapes match the frontend {@code DashboardRuntimeService} exactly: the request carries a list of
 * bindings to run (the frontend sends one binding per call, resolving them in parallel), and the
 * response carries one result per binding. The response is <b>not</b> wrapped in the standard
 * {@code ApiResponse} envelope — the frontend reads {@code res.results[0]} directly.
 */
public final class DashboardBindingDtos {

    private DashboardBindingDtos() {}

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExecuteBindingsRequest {
        /** Conversation this dashboard belongs to (for logging/correlation; optional). */
        private String conversationId;
        private List<BindingRequest> bindings;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BindingRequest {
        private String bindingId;
        private String toolId;
        private Map<String, Object> params;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BindingResult {
        private String bindingId;
        private boolean success;
        /** The tool's full response envelope (e.g. { success, result, code, message }), or null. */
        private Object data;
        private String error;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExecuteBindingsResponse {
        private List<BindingResult> results;
    }
}
