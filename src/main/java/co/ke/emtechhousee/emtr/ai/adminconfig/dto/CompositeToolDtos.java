package co.ke.emtechhousee.emtr.ai.adminconfig.dto;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.HttpStatusMapping;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.PathVariable;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestBody;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestParameter;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ResponseSchema;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DTOs for Composite (canvas-authored) Tool operations (Phase 3/4) and Test-Pipeline runs.
 *
 * <p>The canvas graph is expressed as a list of {@link GraphNode} and {@link GraphEdge}. A node
 * is one of: {@code start}, {@code llm}, {@code http}, {@code end}. HTTP nodes either reference an
 * existing atomic tool ({@code httpMode = "reference"}, {@code toolRef} set) or carry an inline
 * HTTP definition ({@code httpMode = "inline"}, {@code http} set).
 */
public final class CompositeToolDtos {

    private CompositeToolDtos() {}

    // ══════════════════════════════════════════════════════════════════════════
    // Graph shapes (mirror the frontend CanvasState)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Inline HTTP definition carried by an HTTP node when it is not a reference to an existing
     * atomic tool. Structurally the same as an atomic tool's request/response contract.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InlineHttpConfig {
        private ToolDefinition.HttpMethod httpMethod;
        private String endpoint;
        private List<PathVariable> pathVariables;
        private List<RequestParameter> requestParameters;
        private RequestBody requestBody;
        private ResponseSchema responseSchema;
        private HttpStatusMapping httpStatusMapping;
        /**
         * Sample responses captured at authoring time via "Run &amp; Capture" on the curl tab (or pasted
         * manually). Persisted inside the graph JSON so the real success/failure response shapes survive
         * save/reload — the Brain LLM reads the first success sample's body to infer accurate
         * dataMapping dot-paths when building a {@code DashboardSpec}. Mirrors the frontend
         * {@code NodeSampleResponse[]}.
         */
        private List<NodeSampleResponse> sampleResponses;
    }

    /**
     * A single captured sample response for an inline HTTP node. Mirrors the frontend
     * {@code NodeSampleResponse} shape exactly so it round-trips through the graph JSON.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NodeSampleResponse {
        /** "success" for 2xx responses, "failure" for 4xx/5xx or network errors. */
        private String category;
        /** The actual HTTP status code returned (e.g. 200, 404, 500). */
        private Integer httpStatus;
        /** Human-readable label for this sample (e.g. "Normal response", "Not found"). */
        private String label;
        /** Raw JSON string of the response body — pretty-printed for readability. */
        private String body;
        /** ISO timestamp of when this sample was captured. */
        private String capturedAt;
        /** How the sample was obtained: "run" (live) or "manual" (pasted). */
        private String capturedBy;
    }

    /**
     * Configuration for an LLM Resolver node. Kept intentionally small — the resolver receives
     * full run context and emits parameters for the already-determined next node only.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LlmNodeConfig {
        /** Optional instruction/prompt shown to the resolver. */
        private String instruction;
        /** Optional model id override; null means use the profile's brain LLM. */
        private String modelId;
        /** "resolver" (on-success disambiguation) or "error_recovery". */
        private String mode;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Position {
        private double x;
        private double y;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GraphNode {
        private String id;
        /** start | llm | http | end */
        private String type;
        private String label;
        private Position position;

        // HTTP node fields
        /** inline | reference (only for http nodes) */
        private String httpMode;
        /** toolId of an existing atomic tool, or compositeToolId of an existing composite tool
         *  (when httpMode == reference) */
        private String toolRef;
        /** Kind of the referenced tool when httpMode == reference: "atomic" | "composite".
         *  Optional/nullable for older graphs; the engine falls back to registry lookup when absent. */
        private String refKind;
        /** inline HTTP definition (when httpMode == inline) */
        private InlineHttpConfig http;

        // LLM node fields
        private LlmNodeConfig llmConfig;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GraphEdge {
        private String id;
        private String sourceNodeId;
        private String targetNodeId;
        /** success | failure */
        private String type;

        /**
         * Declarative, edge-level parameter bindings (Phase 4).
         *
         * <p>Maps a parameter of the <b>target</b> node to a value drawn from the run so far. Keys
         * are the target node's parameter names; values are canonical references of the form
         * {@code <sourceToolId>.output.<canonicalField>} (the field name must exist in that step's
         * canonicalized {@code responseSchema}/{@code outputSchema}, never a raw controller field),
         * or {@code request.<field>} to bind from the original user request/inputs.
         *
         * <p>Example: {@code { "gl_id": "search_gl.output.gl_id" } }. Resolved deterministically by
         * the execution engine (Phase 6) with no LLM call when a fixed binding exists.
         */
        private Map<String, String> bindings;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CanvasGraph {
        private List<GraphNode> nodes;
        private List<GraphEdge> edges;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Request / Response DTOs
    // ══════════════════════════════════════════════════════════════════════════

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompositeToolRequest {
        /** Optional; derived from name when blank. */
        private String compositeToolId;
        private String name;
        private String description;
        private String category;
        private String tags;
        private CanvasGraph graph;
        private Boolean enabled;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompositeToolDto {
        private UUID id;
        private String compositeToolId;
        private String name;
        private String description;
        private String category;
        private String tags;
        private CanvasGraph graph;
        private boolean enabled;
        private String createdBy;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompositeToolSummary {
        private UUID id;
        private String compositeToolId;
        private String name;
        private String description;
        private String category;
        private int nodeCount;
        private boolean enabled;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompositeToolListResponse {
        private List<CompositeToolSummary> tools;
        private long totalCount;
        private List<String> categories;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToggleEnabledRequest {
        private boolean enabled;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Test-Pipeline DTOs
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Request to test-run a canvas graph. The graph is sent directly (may be unsaved), together
     * with the user-provided context/inputs for the first node.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TestRunRequest {
        /** The graph to execute (as built on the canvas — need not be saved). */
        private CanvasGraph graph;
        /** Free-form context passed to an LLM first node / run context. */
        private String context;
        /** Inputs keyed by parameter name, provided to the first node. */
        private Map<String, Object> inputs;
        /** How many steps to run at most (safety cap). Null → run to a terminal/end node. */
        private Integer maxSteps;
        /** When resuming a paused test run: the snapshot returned by the prior paused response,
         *  optionally with user-edited confirmedInputs. Null for a fresh run. */
        private TestResumeState resumeState;
    }

    /**
     * A serializable snapshot of a paused TEST run, round-tripped between a paused
     * {@link TestRunResponse} and the follow-up resume {@link TestRunRequest}. Mirrors the live
     * engine's resume cursor but travels through the HTTP request/response (the test panel is
     * stateless), so the test preview can simulate pause → proceed exactly like the live path.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TestResumeState {
        private String pendingNodeId;
        private Map<String, Object> confirmedInputs;   // proposed (user-editable) inputs to run with
        private Map<String, Object> accumulatedOutputs;
        private int depth;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TestStepResult {
        private String nodeId;
        private String nodeType;   // llm | http
        private String label;
        private String status;     // SUCCESS | FAILED | SKIPPED | INFO
        // HTTP specifics
        private String httpMethod;
        private String resolvedUrl;
        private Object requestPayload;
        private Integer httpStatus;
        private Integer mappedStatus;
        private Object responseBody;
        private String message;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TestRunResponse {
        private boolean success;
        private String message;
        private List<TestStepResult> steps;
        /** True when the run paused awaiting confirmation of a step's inferred/missing inputs. */
        private boolean paused;
        /** The pending node label + proposed/inferred/missing inputs (present when paused). */
        private TestPendingConfirmation pendingConfirmation;
        /** The resumable snapshot to send back on 'proceed' (present when paused). */
        private TestResumeState resumeState;
    }

    /** UI payload describing a paused test step (parity with the engine's PendingConfirmation). */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TestPendingConfirmation {
        private String pendingNodeId;
        private String pendingNodeLabel;
        private Map<String, Object> proposedInputs;
        private List<String> inferredParams;
        private List<String> missingParams;
        private String prompt;
    }
}
