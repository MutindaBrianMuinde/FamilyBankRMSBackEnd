package co.ke.emtechhousee.emtr.ai.visualize.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Backend mirror of the frontend {@code dashboard-spec.types.ts} contract.
 *
 * <p>The {@link DashboardSpec} is the declarative JSON the Brain LLM produces during the
 * {@code VISUALIZE} flow. It stores tool references and data-mapping paths — never data. Live data is
 * resolved at render time by the frontend {@code DashboardRuntimeService} via the
 * {@code /api/v1/ai/dashboard/execute-bindings} endpoint.
 *
 * <p>Field names here match the frontend interfaces exactly so the spec round-trips through STOMP and
 * the dashboards CRUD without any translation.
 */
public final class DashboardSpecDtos {

    private DashboardSpecDtos() {}

    /** Grid layout descriptor. {@code type} is always {@code "grid"}; {@code columns} is 1–4. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DashboardLayout {
        private String type;      // "grid"
        private Integer columns;  // 1 | 2 | 3 | 4
    }

    /**
     * One data-fetching unit. A single binding → one tool execution → data shared by one or more
     * widgets via {@code dataSource}. {@code toolId} references an atomic or composite tool in the
     * registry (the execution engine resolves either).
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DataBinding {
        private String id;
        private String toolId;
        private Map<String, Object> params;
    }

    /**
     * One widget in the dashboard grid. {@code dataMapping} maps widget field names → dot-notation
     * paths into the binding's response body (full envelope, e.g. {@code result.summary.matched.count}).
     * {@code props} holds visual/behavioural config (colors, icons, column defs, etc.).
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WidgetSpec {
        private String id;
        private String componentType;
        private String title;
        private String subtitle;
        private Integer colspan;   // 1..4 (default 1)
        private Integer rowspan;   // 1..2 (default 1)
        private String dataSource; // id of a DataBinding
        private Map<String, Object> dataMapping;
        private Map<String, Object> props;
    }

    /** The full spec the Brain LLM emits and the frontend renders. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DashboardSpec {
        private String specVersion;        // "1.0"
        private String title;
        private String description;
        private DashboardLayout layout;
        private List<DataBinding> dataBindings;
        private List<WidgetSpec> widgets;
    }
}
