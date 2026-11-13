package co.ke.emtechhousee.emtr.ai.visualize.catalogue;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The static catalogue of widget components the Brain LLM may use when building a {@code DashboardSpec}
 * during the {@code VISUALIZE} flow (Phase 1 — admin-managed in code; a DB-backed CRUD catalogue is a
 * later phase).
 *
 * <p>Each {@link Entry} documents a widget's {@code componentType}, what it is best for, the
 * <b>data shape</b> its {@code dataMapping} must produce (dot-notation paths resolve against the tool's
 * full response envelope, e.g. {@code result.summary.matched.count}), and its {@code props} schema
 * (visual config the widget reads directly, not resolved as paths).
 *
 * <p>The data-shape contracts mirror the frontend widget components in
 * {@code shared/dashboard-renderer/widgets/**} so a spec the Brain produces renders without translation.
 */
public final class ComponentCatalogue {

    private ComponentCatalogue() {}

    /** One widget definition exposed to the Brain LLM (and to admins via the catalogue endpoint). */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Entry {
        private String componentType;
        private String label;
        private String description;
        private String bestFor;
        /** field name → human/LLM description of the mapped value the widget reads. */
        private Map<String, String> dataShape;
        /** prop name → description (type, default, options). */
        private Map<String, String> propsSchema;
        private int colspanMin;
        private int colspanMax;
        @JsonProperty("colspanDefault")
        private int colspanDefault;
    }

    private static final List<Entry> ENTRIES = List.of(
            Entry.builder()
                    .componentType("kpi-card-row")
                    .label("KPI Card Row")
                    .description("A horizontal row of KPI stat cards (icon + number + optional badge).")
                    .bestFor("Summary numbers: counts, totals, percentages across a few metrics.")
                    .dataShape(ordered(
                            "cards", "array of card objects, each: { label: <literal string>, "
                                    + "valuePath: <dot-path to a number>, icon?: <Material Icons name, snake_case>, "
                                    + "color?: <hex color>, badge?: <literal string> }"))
                    .propsSchema(Map.of())
                    .colspanMin(1).colspanMax(4).colspanDefault(4)
                    .build(),
            Entry.builder()
                    .componentType("bar-chart")
                    .label("Bar Chart")
                    .description("ApexCharts bar chart.")
                    .bestFor("Time-series comparisons and volume breakdowns.")
                    .dataShape(ordered(
                            "categories", "dot-path to a string[] of x-axis labels",
                            "series", "array of { name: <literal string>, data: <dot-path to a number[]> }"))
                    .propsSchema(ordered(
                            "colors", "string[] hex bar colors (default brand blue)",
                            "height", "number px (default 220)",
                            "stacked", "boolean (default false)"))
                    .colspanMin(1).colspanMax(4).colspanDefault(2)
                    .build(),
            Entry.builder()
                    .componentType("donut-chart")
                    .label("Donut Chart")
                    .description("ApexCharts donut chart.")
                    .bestFor("Proportional breakdowns and status distributions.")
                    .dataShape(ordered(
                            "series", "array of dot-paths, each resolving to a number (one slice per path)",
                            "labels", "array of literal strings, one per series entry"))
                    .propsSchema(ordered(
                            "colors", "string[] hex segment colors",
                            "height", "number px (default 200)",
                            "showLegend", "boolean (default true)"))
                    .colspanMin(1).colspanMax(3).colspanDefault(2)
                    .build(),
            Entry.builder()
                    .componentType("line-chart")
                    .label("Line Chart")
                    .description("ApexCharts smooth line chart.")
                    .bestFor("Trend lines and running totals over time.")
                    .dataShape(ordered(
                            "categories", "dot-path to a string[] of x-axis labels",
                            "series", "array of { name: <literal string>, data: <dot-path to a number[]> }"))
                    .propsSchema(ordered(
                            "colors", "string[] hex line colors",
                            "height", "number px (default 220)",
                            "smooth", "boolean (default true)",
                            "markers", "boolean (default false)"))
                    .colspanMin(1).colspanMax(4).colspanDefault(2)
                    .build(),
            Entry.builder()
                    .componentType("data-table")
                    .label("Data Table")
                    .description("Interactive records table with built-in search, sorting, pagination "
                            + "and Excel/PDF export.")
                    .bestFor("Record listings, exception lists, audit trails — anything the user may "
                            + "want to search/sort/page through.")
                    .dataShape(ordered(
                            "rows", "dot-path to an array of row objects (used for client-side search/"
                                    + "sort/pagination over the fetched rows)"))
                    .propsSchema(ordered(
                            "columns", "array of { key: <row field>, label: <header>, "
                                    + "type?: 'text'|'number'|'date'|'badge' }. Use type 'badge' for "
                                    + "status fields so they render as house-styled status chips.",
                            "serverSide", "OPTIONAL. Include ONLY when the tool is paginated (exposes "
                                    + "page/size params) and you want search/paging to hit the live "
                                    + "endpoint instead of only the fetched page. Object: { searchParam?: "
                                    + "<tool's search param>, pageParam?: <zero-based page param>, "
                                    + "sizeParam?: <page-size param>, sortByParam?, sortDirParam?, "
                                    + "rowsPath: <dot-path to the rows array in the response>, totalPath?: "
                                    + "<dot-path to the total count>, filters?: [{ param: <tool param>, "
                                    + "label, options: [{ value, label }] }] }. Use the tool's EXACT param "
                                    + "names and the response paths shown for that tool."))
                    .colspanMin(1).colspanMax(4).colspanDefault(4)
                    .build(),
            Entry.builder()
                    .componentType("breakdown-card-list")
                    .label("Breakdown Card List")
                    .description("Vertical list of category + count items with proportional bars.")
                    .bestFor("Category + count breakdowns with a visual bar per row.")
                    .dataShape(ordered(
                            "items", "dot-path to an array of { name: string, count: number } objects"))
                    .propsSchema(ordered(
                            "colors", "string[] hex bar colors (cycled)",
                            "maxBars", "number max items to show (default 7)"))
                    .colspanMin(1).colspanMax(2).colspanDefault(1)
                    .build(),
            Entry.builder()
                    .componentType("stat-summary-card")
                    .label("Stat Summary Card")
                    .description("A single prominent stat: large value + label + optional sub-label.")
                    .bestFor("Key text statements and ratio cards (e.g. \"Match Rate: 90.3%\").")
                    .dataShape(ordered(
                            "value", "dot-path to a number or string",
                            "label", "dot-path to a string (optional; may be set via props.label instead)",
                            "subLabel", "dot-path to a string (optional)"))
                    .propsSchema(ordered(
                            "icon", "Material Icons name, snake_case (optional)",
                            "color", "accent hex color (default brand blue)",
                            "label", "static label override",
                            "subLabel", "static sub-label override",
                            "format", "'number' | 'percent' | 'text' (default 'text')"))
                    .colspanMin(1).colspanMax(2).colspanDefault(1)
                    .build(),
            Entry.builder()
                    .componentType("recon-status-band")
                    .label("Recon Status Band")
                    .description("Horizontal proportional band of recon statuses (matched/exceptions/reversals).")
                    .bestFor("Reconciliation health at a glance.")
                    .dataShape(ordered(
                            "segments", "array of { label: <literal string>, count: <dot-path to a number>, "
                                    + "percentage: <dot-path to a number/percentage> }"))
                    .propsSchema(ordered(
                            "colors", "string[] hex segment colors in order (default green/red/amber)"))
                    .colspanMin(1).colspanMax(4).colspanDefault(4)
                    .build());

    /** All catalogue entries, in display order. */
    public static List<Entry> all() {
        return ENTRIES;
    }

    /** The set of valid {@code componentType} values, for spec validation. */
    public static java.util.Set<String> validComponentTypes() {
        return ENTRIES.stream().map(Entry::getComponentType)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /**
     * Render the catalogue as a compact text block for the Brain prompt — one section per widget with
     * its purpose, required data shape, props, and colspan guidance.
     */
    public static String toPromptBlock() {
        StringBuilder sb = new StringBuilder();
        for (Entry e : ENTRIES) {
            sb.append("- componentType: ").append(e.getComponentType()).append('\n')
              .append("  bestFor: ").append(e.getBestFor()).append('\n')
              .append("  colspan: min ").append(e.getColspanMin())
              .append(", max ").append(e.getColspanMax())
              .append(", default ").append(e.getColspanDefault()).append('\n')
              .append("  dataMapping fields (string values are resolved as dot-paths into the tool response):\n");
            e.getDataShape().forEach((k, v) -> sb.append("    - ").append(k).append(": ").append(v).append('\n'));
            if (e.getPropsSchema() != null && !e.getPropsSchema().isEmpty()) {
                sb.append("  props (visual config, used verbatim — NOT resolved as paths):\n");
                e.getPropsSchema().forEach((k, v) -> sb.append("    - ").append(k).append(": ").append(v).append('\n'));
            }
        }
        return sb.toString();
    }

    /** Build an insertion-ordered map from alternating key/value varargs. */
    private static Map<String, String> ordered(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }
}
