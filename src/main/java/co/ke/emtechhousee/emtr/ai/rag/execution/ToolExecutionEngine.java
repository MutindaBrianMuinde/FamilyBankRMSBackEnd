package co.ke.emtechhousee.emtr.ai.rag.execution;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CanvasGraph;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CompositeToolDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphEdge;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.InlineHttpConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.LlmNodeConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.HttpStatusMapping;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.PathVariable;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestBody;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestParameter;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToolDefinitionDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.CompositeToolService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolDefinitionService;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Reusable tool execution core (Phase 6).
 *
 * <p>Executes a planned tool by id as the requesting user, replaying the caller's auth so the
 * existing authorization layer applies exactly as it would to a direct call. A tool id may resolve
 * to either:
 * <ul>
 *   <li>an <b>atomic</b> tool — a single controller endpoint (see {@code ai_tool_definition}); or</li>
 *   <li>a <b>composite</b> tool — a canvas graph of nodes/edges (see {@code ai_composite_tool_definition}).</li>
 * </ul>
 * Callers use the single {@link #execute(String, Map, AgentAuthContext)} entry point and never need
 * to know which kind a tool is; this class resolves the kind and dispatches accordingly. HTTP call
 * mechanics (path-variable substitution, query params, request body from declared fields, status
 * mapping) are shared between the atomic path and each HTTP node of a composite graph. This mirrors
 * {@code CompositeToolTestRunner} but takes an {@link AgentAuthContext} captured at STOMP connect
 * instead of an {@code HttpServletRequest}, so it works on the WebSocket path.
 *
 * <h3>Security</h3>
 * No service account is ever used. If the {@link AgentAuthContext} lacks a token, the self-call will
 * simply be rejected by {@code AuthTokenFilter} (401) — the engine never elevates privileges.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ToolExecutionEngine {

    private final ToolDefinitionService toolDefinitionService;
    private final CompositeToolService compositeToolService;
    private final AgentTokenService agentTokenService;
    private final RestTemplate aiRestTemplate;
    private final co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver modelResolver;
    private final com.fasterxml.jackson.databind.ObjectMapper aiObjectMapper;

    @Value("${server.port:3324}")
    private int serverPort;

    /** Matches CompositeToolTestRunner's cap — never walk a runaway graph. */
    private static final int MAX_GRAPH_NODES = 25;

    /** Result of executing one atomic tool step. */
    @Data
    @Builder
    public static class StepExecution {
        private String toolId;
        private boolean success;
        private String httpMethod;
        private String resolvedUrl;
        private Object requestPayload;
        private Integer httpStatus;
        private Integer mappedStatus;
        private Object responseBody;
        /** Extracted data payload (per httpStatusMapping.dataField) — used for step chaining. */
        private Object data;
        private String message;
        /** The tool's linked KB doc chunk id, for error-recovery lookups. */
        private String docId;

        /**
         * When true, the composite run stopped BEFORE a step because it needs the user to confirm
         * inferred/missing inputs (Phase 4). {@link #pending} carries the resumable cursor; the run
         * did NOT execute the pending node. success is false while paused (nothing completed).
         */
        private boolean paused;
        private PendingConfirmation pending;
    }

    /**
     * A resumable cursor for a composite run paused awaiting user confirmation (Phase 4).
     *
     * <p>Carries everything needed to re-enter {@code executeComposite} at exactly the pending node
     * without re-running any completed step: the composite tool id, the pending node id, the inputs
     * proposed for that node (deterministic + resolver-inferred), which of those were inferred/missing
     * (so the UI can flag them), and the accumulated prior-step outputs to seed the resumed run.
     */
    @Data
    @Builder
    public static class PendingConfirmation {
        /** Composite tool id whose graph is paused. */
        private String compositeToolId;
        /** Node id we are about to execute but paused before. */
        private String pendingNodeId;
        /** Human label of the pending node (for the confirm UI). */
        private String pendingNodeLabel;
        /** All inputs proposed for the pending node (deterministic + inferred). */
        private Map<String, Object> proposedInputs;
        /** Param names whose values were INFERRED by a resolver (need confirmation). */
        private List<String> inferredParams;
        /** Required param names that are still MISSING (no value/binding/default). */
        private List<String> missingParams;
        /** Accumulated prior-step outputs (ref -> data), to seed the resumed run. */
        private Map<String, Object> accumulatedOutputs;
        /** Depth in the composite nesting stack at which the pause occurred. */
        private int depth;
        /** A short, user-facing description of what will run next. */
        private String prompt;
    }

    /**
     * Execute a planned tool by id, resolving its kind (atomic or composite) and dispatching.
     * This is the single entry point callers should use.
     *
     * @param toolId     the tool id (atomic tool id or composite tool id) the planner produced
     * @param parameters flat map of parameter/body/path values (as produced by the planner)
     * @param auth       the caller's forwardable auth context (captured at connect)
     * @return a {@link StepExecution} describing the outcome (never throws for HTTP errors)
     */
    public StepExecution execute(String toolId, Map<String, Object> parameters, AgentAuthContext auth) {
        // Keep the forwarded token fresh: if the token captured at connect has since expired, mint a
        // current one from the captured refresh token (same identity, via existing auth primitives).
        AgentAuthContext liveAuth = auth;
        if (auth != null) {
            String freshToken = agentTokenService.resolveValidAccessToken(auth);
            if (freshToken == null) {
                return StepExecution.builder()
                        .toolId(toolId).success(false)
                        .message("Your login session has expired and could not be refreshed. Please log in again and retry.")
                        .build();
            }
            liveAuth = auth.withAccessToken(freshToken);
        }

        // Atomic first (the common case), then composite. A tool id lives in exactly one registry.
        if (toolDefinitionService.getByToolId(toolId).isPresent()) {
            return executeAtomic(toolId, parameters, liveAuth);
        }
        Optional<CompositeToolDto> composite = safeGetComposite(toolId);
        if (composite.isPresent()) {
            return executeComposite(composite.get(), parameters, liveAuth, new java.util.HashSet<>(), 1);
        }
        // Neither registry knows this id — surface a clear, diagnosable error.
        List<String> knownAtomic = safeListToolIds();
        log.warn("┌─ [EXEC] Unknown tool id '{}' — not atomic, not composite. Registered atomic ids ({}): {}",
                toolId, knownAtomic.size(), knownAtomic);
        return StepExecution.builder()
                .toolId(toolId).success(false)
                .message("Unknown tool '" + toolId + "' — no such atomic or composite tool is registered.")
                .build();
    }

    /**
     * Execute a single atomic tool by id with the given parameters, as the authenticated caller.
     *
     * @param toolId     the atomic tool id (e.g. "create_currency")
     * @param parameters flat map of parameter/body/path values (as produced by the planner)
     * @param auth       the caller's forwardable auth context (captured at connect)
     * @return a {@link StepExecution} describing the outcome (never throws for HTTP errors)
     */
    public StepExecution executeAtomic(String toolId, Map<String, Object> parameters, AgentAuthContext auth) {
        Map<String, Object> inputs = parameters != null ? parameters : Map.of();
        log.info("┌─ [EXEC] Atomic tool requested: toolId='{}'", toolId);
        log.debug("│   params={}", inputs);

        Optional<ToolDefinitionDto> toolOpt = toolDefinitionService.getByToolId(toolId);
        if (toolOpt.isEmpty()) {
            // Most common failure: the planner emitted a tool id that isn't registered. Log the
            // registered ids so the mismatch is obvious in the trace.
            List<String> known = safeListToolIds();
            log.warn("│  ✗ [EXEC] Unknown atomic tool id '{}'. Registered atomic ids ({}): {}",
                    toolId, known.size(), known);
            log.info("└─ [EXEC] Aborted: atomic tool '{}' not registered", toolId);
            return StepExecution.builder()
                    .toolId(toolId).success(false)
                    .message("Unknown tool '" + toolId + "' — no such atomic tool is registered.")
                    .build();
        }
        ToolDefinitionDto tool = toolOpt.get();
        if (!tool.isEnabled()) {
            log.warn("│  ✗ [EXEC] Tool '{}' is disabled", toolId);
            log.info("└─ [EXEC] Aborted: tool '{}' disabled", toolId);
            return StepExecution.builder()
                    .toolId(toolId).success(false).docId(tool.getDocId())
                    .message("Tool '" + toolId + "' is disabled and cannot be executed.")
                    .build();
        }

        // Delegate the HTTP mechanics to the shared core (also used by composite HTTP nodes).
        HttpContract contract = HttpContract.builder()
                .httpMethod(tool.getHttpMethod())
                .endpoint(tool.getEndpoint())
                .pathVariables(tool.getPathVariables())
                .requestParameters(tool.getRequestParameters())
                .requestBody(tool.getRequestBody())
                .httpStatusMapping(tool.getHttpStatusMapping())
                .build();
        return callHttp(toolId, tool.getDocId(), contract, inputs, auth);
    }

    /**
     * Execute a composite tool: walk its canvas graph, running each HTTP node against the app's own
     * API as the caller. LLM-resolver nodes are treated as pass-throughs here (the resolver is a
     * later enhancement); deterministic edge {@code bindings} of the form {@code request.<field>}
     * feed values from the original inputs into subsequent nodes. The step succeeds only if every
     * HTTP node succeeds; the last HTTP node's outcome is surfaced as the step result.
     */
    private StepExecution executeComposite(CompositeToolDto composite, Map<String, Object> parameters, AgentAuthContext auth) {
        return executeComposite(composite, parameters, auth, new java.util.HashSet<>(), 1);
    }

    /**
     * Execute a composite tool graph, supporting nested composite references. A reference node whose
     * {@code toolRef} is itself a composite tool runs that tool's sub-graph via the same procedure
     * (bounded by a visited-set for cycle safety and a depth cap). LLM-resolver nodes are still
     * pass-throughs in this phase (Phase 3 executes them); deterministic {@code request.<field>}
     * bindings feed inputs to subsequent nodes.
     */
    private StepExecution executeComposite(CompositeToolDto composite, Map<String, Object> parameters,
                                           AgentAuthContext auth, java.util.Set<String> visited, int depth) {
        return executeComposite(composite, parameters, auth, visited, depth, null);
    }

    /**
     * Execute (or resume) a composite graph. When {@code resume} is non-null and targets THIS
     * composite, the walk seeds the accumulated outputs + confirmed inputs and re-enters at the
     * pending node — so already-completed, side-effecting steps are never re-run (Phase 4).
     */
    private StepExecution executeComposite(CompositeToolDto composite, Map<String, Object> parameters,
                                           AgentAuthContext auth, java.util.Set<String> visited, int depth,
                                           ResumeCursor resume) {
        String compositeId = composite.getCompositeToolId();
        Map<String, Object> inputs = new HashMap<>(parameters != null ? parameters : Map.of());
        log.info("┌─ [EXEC] Composite tool requested: toolId='{}' ({}) depth={}{}", compositeId, composite.getName(), depth,
                resume != null ? " [RESUME @" + resume.pendingNodeId + "]" : "");

        if (!composite.isEnabled()) {
            log.info("└─ [EXEC] Aborted: composite '{}' disabled", compositeId);
            return StepExecution.builder().toolId(compositeId).success(false)
                    .message("Tool '" + compositeId + "' is disabled and cannot be executed.").build();
        }

        // Cycle / depth protection for nested composite references.
        if (visited.contains(compositeId)) {
            log.warn("└─ [EXEC] Aborted: composite '{}' forms a reference cycle {}", compositeId, visited);
            return StepExecution.builder().toolId(compositeId).success(false)
                    .message("This tool references itself (cycle detected) and cannot run.").build();
        }
        if (depth > CompositeToolService.MAX_COMPOSITE_DEPTH) {
            log.warn("└─ [EXEC] Aborted: composite '{}' exceeds max nesting depth {}", compositeId, CompositeToolService.MAX_COMPOSITE_DEPTH);
            return StepExecution.builder().toolId(compositeId).success(false)
                    .message("This tool nests composite tools too deeply (max "
                            + CompositeToolService.MAX_COMPOSITE_DEPTH + ").").build();
        }
        visited.add(compositeId);

        CanvasGraph graph = composite.getGraph();
        try {
            compositeToolService.validateGraph(graph);
        } catch (IllegalArgumentException e) {
            log.warn("└─ [EXEC] Composite '{}' graph invalid: {}", compositeId, e.getMessage());
            visited.remove(compositeId);
            return StepExecution.builder().toolId(compositeId).success(false)
                    .message("This tool's definition is invalid: " + e.getMessage()).build();
        }

        Map<String, GraphNode> byId = new HashMap<>();
        for (GraphNode n : graph.getNodes()) byId.put(n.getId(), n);

        // Accumulated per-step outputs for output-chaining bindings (<ref>.output.<field>) and as
        // context for resolver nodes. Keyed by the node's stable ref (toolRef if any, else node id).
        Map<String, Object> outputs = new LinkedHashMap<>();
        // Track which input keys were INFERRED by a resolver (vs deterministic), to drive the pause
        // decision. Confirmed-on-resume inputs are treated as deterministic (removed from this set).
        java.util.Set<String> inferredKeys = new java.util.HashSet<>();

        GraphNode current;
        String incomingEdgeType = "success"; // how we arrived at `current` (start → success)
        boolean resumingHere = resume != null && compositeId.equals(resume.compositeToolId);
        if (resumingHere) {
            // Seed prior outputs + confirmed inputs and re-enter at the pending node. The confirmed
            // inputs are now user-approved → deterministic, so this node won't pause again on them.
            if (resume.accumulatedOutputs != null) outputs.putAll(resume.accumulatedOutputs);
            if (resume.confirmedInputs != null) inputs.putAll(resume.confirmedInputs);
            current = byId.get(resume.pendingNodeId);
            if (current == null) {
                visited.remove(compositeId);
                return StepExecution.builder().toolId(compositeId).success(false)
                        .message("Could not resume — the step to continue from no longer exists.").build();
            }
        } else {
            current = compositeToolService.firstOperationalNode(graph);
        }
        int executed = 0;
        int httpNodes = 0;
        boolean overallSuccess = true;
        StepExecution lastHttp = null;

        while (current != null && executed < MAX_GRAPH_NODES) {
            String type = current.getType() == null ? "" : current.getType().toLowerCase(Locale.ROOT);
            if ("end".equals(type)) break;

            // ── PAUSE DECISION (Phase 4) ──────────────────────────────────────────
            // Before running an HTTP/composite node, check whether every REQUIRED input is satisfied
            // deterministically. If any required param was resolver-inferred or is missing, pause and
            // return a resumable cursor instead of executing (auto-proceed only on deterministic).
            if (("http".equals(type)) && !(resumingHere && current.getId().equals(resume.pendingNodeId))) {
                PendingConfirmation pc = pauseDecision(current, compositeId, inputs, inferredKeys, outputs, depth);
                if (pc != null) {
                    visited.remove(compositeId);
                    return StepExecution.builder().toolId(compositeId).success(false)
                            .paused(true).pending(pc)
                            .message(pc.getPrompt()).build();
                }
            }
            // On the resumed node itself, we proceed once (the user already confirmed its inputs).
            resumingHere = false;

            boolean stepOk = true;
            if ("http".equals(type)) {
                httpNodes++;
                if (compositeToolService.isCompositeReference(current)) {
                    // Nested composite: run the referenced tool's whole graph as a sub-run, sharing
                    // the current inputs and the visited-set/depth for cycle + depth protection.
                    Optional<CompositeToolDto> sub = safeGetComposite(current.getToolRef());
                    if (sub.isEmpty()) {
                        lastHttp = StepExecution.builder().toolId(compositeId).success(false)
                                .message("A referenced tool ('" + current.getToolRef() + "') could not be found.").build();
                        overallSuccess = false;
                        break;
                    }
                    lastHttp = executeComposite(sub.get(), inputs, auth, visited, depth + 1);
                    if (lastHttp.isPaused()) {
                        // A nested composite paused for confirmation — bubble the cursor up unchanged.
                        visited.remove(compositeId);
                        return lastHttp;
                    }
                    stepOk = lastHttp.isSuccess();
                    if (!stepOk) overallSuccess = false;
                    outputs.put(refOf(current), lastHttp.getData() != null ? lastHttp.getData() : lastHttp.getResponseBody());
                    executed++;
                } else {
                    HttpContract contract = resolveNodeContract(current);
                    if (contract == null) {
                        log.warn("│  ✗ [EXEC] composite '{}' node '{}' has no resolvable endpoint", compositeId, current.getId());
                        lastHttp = StepExecution.builder().toolId(compositeId).success(false)
                                .message("A step in this tool has no resolvable endpoint.").build();
                        overallSuccess = false;
                        break;
                    }
                    lastHttp = callHttp(compositeId, null, contract, inputs, auth);
                    stepOk = lastHttp.isSuccess();
                    if (!stepOk) overallSuccess = false;
                    outputs.put(refOf(current), lastHttp.getData() != null ? lastHttp.getData() : lastHttp.getResponseBody());
                    executed++;
                }
            } else if ("llm".equals(type)) {
                // Execute the resolver per the user's design. Behavior is derived from context:
                //  - arrived via a FAILURE edge  → interpret the prior error into a user-facing message
                //  - next node is HTTP/composite → produce that node's input parameters
                //  - no next node (end of flow)  → produce a final summary
                GraphNode next = nextNode(graph, byId, current, true);
                ResolverOutcome ro = runResolver(current, incomingEdgeType, next, inputs, outputs, lastHttp);
                executed++;
                if (ro.paramsForNext != null && next != null) {
                    // Merge only keys that match the next node's declared parameter names.
                    Map<String, Object> mapped = constrainToContract(ro.paramsForNext, next);
                    inputs.putAll(mapped);
                    // These were produced by the resolver's inference → flag for confirmation so the
                    // pause decision on the next node treats them as needing user approval.
                    inferredKeys.addAll(mapped.keySet());
                }
                if (ro.message != null && !ro.message.isBlank()) {
                    // Carry the resolver's message forward as the surfaced outcome text.
                    if (lastHttp == null) lastHttp = StepExecution.builder().toolId(compositeId).build();
                    lastHttp.setMessage(ro.message);
                }
                // A resolver on a failure edge is terminal for this branch (it explained the error).
                if ("failure".equalsIgnoreCase(incomingEdgeType)) {
                    overallSuccess = false;
                    if (lastHttp != null) lastHttp.setSuccess(false);
                    break;
                }
                // Otherwise follow the resolver's own success edge to the next node.
                GraphNode after = nextNode(graph, byId, current, true);
                incomingEdgeType = "success";
                current = after;
                continue;
            } else {
                // start/unknown — skip to next.
                current = nextNode(graph, byId, current, true);
                incomingEdgeType = "success";
                continue;
            }

            // Follow the success/failure edge; apply deterministic bindings to feed the next node.
            GraphNode next = nextNode(graph, byId, current, stepOk);
            applyBindings(graph, current, next, inputs, outputs, inferredKeys);
            incomingEdgeType = stepOk ? "success" : "failure";
            current = next;
            if (!stepOk) {
                // If the failure edge leads to a resolver, let it run to interpret the error;
                // otherwise stop here.
                if (current != null && "llm".equalsIgnoreCase(current.getType())) {
                    continue;
                }
                break;
            }
        }

        if (httpNodes == 0 && lastHttp == null) {
            log.info("└─ [EXEC] Composite '{}' had no HTTP nodes to execute", compositeId);
            visited.remove(compositeId);
            return StepExecution.builder().toolId(compositeId).success(false)
                    .message("This tool has no runnable steps.").build();
        }

        log.info("└─ [EXEC] Composite '{}' done: success={} ({} node(s) executed)", compositeId, overallSuccess, executed);
        StepExecution result = lastHttp != null ? lastHttp : StepExecution.builder().toolId(compositeId).build();
        // Report under the composite's id and reflect the aggregate outcome.
        result.setToolId(compositeId);
        result.setSuccess(overallSuccess);
        if (overallSuccess && (result.getMessage() == null || result.getMessage().isBlank())) {
            result.setMessage("Succeeded");
        }
        visited.remove(compositeId);
        return result;
    }

    /** Best-effort list of registered tool ids for diagnostics; never throws. */
    private List<String> safeListToolIds() {
        try {
            return toolDefinitionService.listToolIds();
        } catch (Exception e) {
            log.debug("Could not list tool ids for diagnostics: {}", e.getMessage());
            return List.of();
        }
    }

    /** Best-effort composite lookup by id; never throws. */
    private Optional<CompositeToolDto> safeGetComposite(String toolId) {
        try {
            return compositeToolService.getByCompositeToolId(toolId);
        } catch (Exception e) {
            log.debug("Composite lookup failed for '{}': {}", toolId, e.getMessage());
            return Optional.empty();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Shared HTTP call core (used by the atomic path and by each composite HTTP node)
    // ══════════════════════════════════════════════════════════════════════════

    /** A resolved HTTP contract — either an atomic tool or a composite HTTP node. */
    @Data
    @Builder
    private static class HttpContract {
        private ToolDefinition.HttpMethod httpMethod;
        private String endpoint;
        private List<PathVariable> pathVariables;
        private List<RequestParameter> requestParameters;
        private RequestBody requestBody;
        private HttpStatusMapping httpStatusMapping;
    }

    /** Issue one HTTP call for the given contract + inputs, as the caller. Never throws for HTTP errors. */
    private StepExecution callHttp(String reportToolId, String docId, HttpContract c,
                                   Map<String, Object> inputs, AgentAuthContext auth) {
        ToolDefinition.HttpMethod method = c.getHttpMethod() != null ? c.getHttpMethod() : ToolDefinition.HttpMethod.GET;

        // 1) Substitute path variables from inputs (or declared defaults).
        String path = c.getEndpoint();
        if (c.getPathVariables() != null) {
            for (PathVariable pv : c.getPathVariables()) {
                Object val = inputs.get(pv.getName());
                if (val == null && pv.getDefaultValue() != null && !pv.getDefaultValue().isBlank()) {
                    val = pv.getDefaultValue();
                }
                if (val != null) {
                    path = path.replace("{" + pv.getName() + "}", String.valueOf(val));
                }
            }
        }

        // 2) Build the URL with query parameters from inputs (or declared defaults).
        String baseUrl = "http://localhost:" + serverPort;
        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromHttpUrl(baseUrl + path);
        if (c.getRequestParameters() != null) {
            for (RequestParameter rp : c.getRequestParameters()) {
                Object val = inputs.containsKey(rp.getName()) ? inputs.get(rp.getName())
                        : (rp.getDefaultValue() != null && !rp.getDefaultValue().isBlank() ? rp.getDefaultValue() : null);
                if (val != null) {
                    uriBuilder.queryParam(rp.getName(), val);
                }
            }
        }
        String resolvedUrl = uriBuilder.toUriString();

        // 3) Build the request body from declared fields only (or their declared defaults).
        Object body = null;
        if (c.getRequestBody() != null && c.getRequestBody().getFields() != null
                && !c.getRequestBody().getFields().isEmpty()) {
            Map<String, Object> payload = new LinkedHashMap<>();
            c.getRequestBody().getFields().forEach(f -> {
                if (inputs.containsKey(f.getName())) {
                    payload.put(f.getName(), inputs.get(f.getName()));
                } else if (f.getDefaultValue() != null && !f.getDefaultValue().isBlank()) {
                    payload.put(f.getName(), f.getDefaultValue());
                }
            });
            body = payload;
        }

        // 4) Forward the caller's auth context (cookie + identifying headers).
        HttpHeaders headers = buildForwardedHeaders(auth, c.getRequestBody());
        HttpEntity<Object> entity = new HttpEntity<>(body, headers);
        HttpMethod springMethod = HttpMethod.valueOf(method.name());

        StepExecution.StepExecutionBuilder rb = StepExecution.builder()
                .toolId(reportToolId)
                .docId(docId)
                .httpMethod(method.name())
                .resolvedUrl(resolvedUrl)
                .requestPayload(body);

        log.info("│   [EXEC] Resolved {} {} | body={} | auth: token={}, x-user-id={}, entityId={}",
                method.name(), resolvedUrl, body != null,
                auth != null && auth.hasToken(),
                auth != null ? auth.xUserId() : null,
                auth != null ? auth.entityId() : null);

        try {
            ResponseEntity<Object> response = aiRestTemplate.exchange(resolvedUrl, springMethod, entity, Object.class);
            int httpStatus = response.getStatusCode().value();
            Object responseBody = response.getBody();
            Integer mapped = mapStatus(c.getHttpStatusMapping(), responseBody, httpStatus);
            boolean ok = isSuccess(c.getHttpStatusMapping(), mapped, httpStatus);

            log.info("└─ [EXEC] '{}' → HTTP {} (mapped {}) success={}", reportToolId, httpStatus, mapped, ok);
            return rb.httpStatus(httpStatus)
                    .mappedStatus(mapped)
                    .responseBody(responseBody)
                    .data(extractData(c.getHttpStatusMapping(), responseBody))
                    .success(ok)
                    .message(ok ? "Succeeded" : "The operation returned a non-success status.")
                    .build();
        } catch (HttpStatusCodeException e) {
            int httpStatus = e.getStatusCode().value();
            log.warn("└─ [EXEC] '{}' → HTTP {} error. Body: {}", reportToolId, httpStatus, e.getResponseBodyAsString());
            return rb.httpStatus(httpStatus)
                    .responseBody(safeBody(e.getResponseBodyAsString()))
                    .success(false)
                    .message("Request failed with HTTP " + httpStatus)
                    .build();
        } catch (Exception e) {
            log.warn("└─ [EXEC] '{}' execution failed: {}", reportToolId, e.getMessage(), e);
            return rb.success(false)
                    .message("Request failed: " + e.getMessage())
                    .build();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Composite graph helpers
    // ══════════════════════════════════════════════════════════════════════════

    /** Resolve an HTTP node's contract, either inline or from a referenced atomic tool. */
    private HttpContract resolveNodeContract(GraphNode node) {
        boolean isReference = "reference".equalsIgnoreCase(node.getHttpMode())
                || (node.getToolRef() != null && !node.getToolRef().isBlank() && node.getHttp() == null);

        if (isReference && node.getToolRef() != null) {
            Optional<ToolDefinitionDto> tool = toolDefinitionService.getByToolId(node.getToolRef());
            if (tool.isEmpty()) return null;
            ToolDefinitionDto t = tool.get();
            return HttpContract.builder()
                    .httpMethod(t.getHttpMethod())
                    .endpoint(t.getEndpoint())
                    .pathVariables(t.getPathVariables())
                    .requestParameters(t.getRequestParameters())
                    .requestBody(t.getRequestBody())
                    .httpStatusMapping(t.getHttpStatusMapping())
                    .build();
        }

        InlineHttpConfig h = node.getHttp();
        if (h == null || h.getEndpoint() == null || h.getEndpoint().isBlank()) return null;
        return HttpContract.builder()
                .httpMethod(h.getHttpMethod())
                .endpoint(h.getEndpoint())
                .pathVariables(h.getPathVariables())
                .requestParameters(h.getRequestParameters())
                .requestBody(h.getRequestBody())
                .httpStatusMapping(h.getHttpStatusMapping())
                .build();
    }

    /** Choose the next node by following the current node's success/failure edge. */
    private GraphNode nextNode(CanvasGraph graph, Map<String, GraphNode> byId, GraphNode current, boolean succeeded) {
        if (graph.getEdges() == null) return null;
        String desired = succeeded ? "success" : "failure";
        GraphEdge match = null;
        GraphEdge any = null;
        for (GraphEdge e : graph.getEdges()) {
            if (current.getId().equals(e.getSourceNodeId())) {
                if (any == null) any = e;
                if (desired.equalsIgnoreCase(e.getType())) {
                    match = e;
                    break;
                }
            }
        }
        GraphEdge chosen = match != null ? match : any;
        return chosen != null ? byId.get(chosen.getTargetNodeId()) : null;
    }

    /**
     * Apply deterministic edge bindings from the traversed edge onto the shared inputs so the next
     * node can read them. Two forms are supported, both resolved WITHOUT an LLM call:
     * <ul>
     *   <li>{@code request.<field>} — copy from the original run inputs.</li>
     *   <li>{@code <sourceRef>.output.<field>} — copy from a prior step's recorded output.</li>
     * </ul>
     */
    private void applyBindings(CanvasGraph graph, GraphNode from, GraphNode to,
                              Map<String, Object> inputs, Map<String, Object> outputs,
                              java.util.Set<String> inferredKeys) {
        if (to == null || graph.getEdges() == null) return;
        for (GraphEdge e : graph.getEdges()) {
            if (from.getId().equals(e.getSourceNodeId()) && to.getId().equals(e.getTargetNodeId())
                    && e.getBindings() != null) {
                e.getBindings().forEach((targetParam, ref) -> {
                    Object val = resolveBindingRef(ref, inputs, outputs);
                    if (val != null) {
                        inputs.put(targetParam, val);
                        // A deterministic binding supplies this value → no confirmation needed.
                        if (inferredKeys != null) inferredKeys.remove(targetParam);
                    }
                });
            }
        }
    }

    /** Resolve a binding reference token to a value, or null if it can't be resolved. */
    private Object resolveBindingRef(String ref, Map<String, Object> inputs, Map<String, Object> outputs) {
        if (ref == null || ref.isBlank()) return null;
        if (ref.startsWith("request.")) {
            String field = ref.substring("request.".length());
            return inputs.get(field);
        }
        // <sourceRef>.output.<field> — read from the prior step's recorded output object.
        int marker = ref.indexOf(".output.");
        if (marker > 0) {
            String sourceRef = ref.substring(0, marker);
            String field = ref.substring(marker + ".output.".length());
            Object source = outputs.get(sourceRef);
            return readField(source, field);
        }
        return null;
    }

    /** Read a (possibly dotted) field path from a Map/POJO-ish output object. */
    @SuppressWarnings("unchecked")
    private Object readField(Object source, String path) {
        if (source == null || path == null || path.isBlank()) return null;
        Object cur = source;
        for (String seg : path.split("\\.")) {
            if (cur instanceof Map<?, ?> m) {
                cur = ((Map<String, Object>) m).get(seg);
            } else {
                return null;
            }
            if (cur == null) return null;
        }
        return cur;
    }

    /** Stable reference token for a node: its toolRef if set, else its node id. */
    private String refOf(GraphNode node) {
        return node.getToolRef() != null && !node.getToolRef().isBlank() ? node.getToolRef().trim() : node.getId();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Pause / resume (Phase 4)
    // ══════════════════════════════════════════════════════════════════════════

    /** Resume cursor passed back into the engine to continue a paused composite run. */
    @Data
    @Builder
    public static class ResumeCursor {
        private String compositeToolId;
        private String pendingNodeId;
        private Map<String, Object> confirmedInputs;
        private Map<String, Object> accumulatedOutputs;
        private int depth;
    }

    /**
     * Resume a previously-paused composite run at its pending node with the user-confirmed inputs.
     * Completed steps are NOT re-run (their outputs are seeded from the cursor).
     */
    public StepExecution resumeComposite(String compositeToolId, ResumeCursor cursor, AgentAuthContext auth) {
        AgentAuthContext liveAuth = auth;
        if (auth != null) {
            String freshToken = agentTokenService.resolveValidAccessToken(auth);
            if (freshToken == null) {
                return StepExecution.builder().toolId(compositeToolId).success(false)
                        .message("Your login session has expired and could not be refreshed. Please log in again and retry.")
                        .build();
            }
            liveAuth = auth.withAccessToken(freshToken);
        }
        Optional<CompositeToolDto> composite = safeGetComposite(compositeToolId);
        if (composite.isEmpty()) {
            return StepExecution.builder().toolId(compositeToolId).success(false)
                    .message("Could not resume — the tool no longer exists.").build();
        }
        return executeComposite(composite.get(), cursor.getConfirmedInputs(), liveAuth,
                new java.util.HashSet<>(), Math.max(1, cursor.getDepth()), cursor);
    }

    /**
     * Decide whether to pause before executing {@code node}. Returns a {@link PendingConfirmation}
     * when any REQUIRED parameter of the node is resolver-inferred or missing (no value / binding /
     * default); returns {@code null} to auto-proceed when every required param is deterministic.
     */
    PendingConfirmation pauseDecision(GraphNode node, String compositeId, Map<String, Object> inputs,
                                              java.util.Set<String> inferredKeys, Map<String, Object> outputs, int depth) {
        HttpContract c = resolveNodeContract(node);
        if (c == null) return null; // composite refs / unresolved handled elsewhere

        List<String> inferred = new java.util.ArrayList<>();
        List<String> missing = new java.util.ArrayList<>();

        java.util.function.BiConsumer<String, Boolean> check = (name, required) -> {
            if (name == null || name.isBlank()) return;
            boolean present = inputs.containsKey(name) && inputs.get(name) != null;
            if (inferredKeys.contains(name)) {
                inferred.add(name);              // value came from resolver inference → confirm
            } else if (required && !present) {
                missing.add(name);               // required but unsatisfied → ask
            }
        };

        if (c.getPathVariables() != null)
            c.getPathVariables().forEach(pv -> {
                boolean hasDefault = pv.getDefaultValue() != null && !pv.getDefaultValue().isBlank();
                check.accept(pv.getName(), pv.isRequired() && !hasDefault);
            });
        if (c.getRequestParameters() != null)
            c.getRequestParameters().forEach(rp -> {
                boolean hasDefault = rp.getDefaultValue() != null && !rp.getDefaultValue().isBlank();
                check.accept(rp.getName(), rp.isRequired() && !hasDefault);
            });
        if (c.getRequestBody() != null && c.getRequestBody().getFields() != null)
            c.getRequestBody().getFields().forEach(f -> {
                boolean hasDefault = f.getDefaultValue() != null && !f.getDefaultValue().isBlank();
                check.accept(f.getName(), f.isRequired() && !hasDefault);
            });

        if (inferred.isEmpty() && missing.isEmpty()) {
            return null; // all deterministic → auto-proceed
        }

        String label = node.getLabel() != null ? node.getLabel() : node.getId();
        String prompt;
        if (!missing.isEmpty()) {
            prompt = "Before I run \"" + label + "\", I still need: " + String.join(", ", missing)
                    + (inferred.isEmpty() ? "." : "; and please confirm: " + String.join(", ", inferred) + ".");
        } else {
            prompt = "I inferred these inputs for \"" + label + "\": " + String.join(", ", inferred)
                    + ". Reply 'proceed' to run it, or tell me what to change.";
        }

        // Only surface the node's declared params in the proposed set (avoid leaking unrelated inputs).
        java.util.Set<String> names = contractParamNames(node);
        Map<String, Object> proposed = new LinkedHashMap<>();
        for (String n : names) if (inputs.containsKey(n)) proposed.put(n, inputs.get(n));

        return PendingConfirmation.builder()
                .compositeToolId(compositeId)
                .pendingNodeId(node.getId())
                .pendingNodeLabel(label)
                .proposedInputs(proposed)
                .inferredParams(inferred)
                .missingParams(missing)
                .accumulatedOutputs(new LinkedHashMap<>(outputs))
                .depth(depth)
                .prompt(prompt)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // LLM Resolver node execution (Phase 3)
    // ══════════════════════════════════════════════════════════════════════════

    /** Outcome of a resolver node: params to feed the next node, and/or a user-facing message. */
    private static class ResolverOutcome {
        Map<String, Object> paramsForNext;
        String message;
    }

    /**
     * Run an LLM-Resolver node. Its behavior is derived from context (never hardcoded to a scenario):
     * <ul>
     *   <li>arrived via a <b>failure</b> edge → interpret the prior step's error into a clear,
     *       user-facing message ({@code message} set).</li>
     *   <li>next node is HTTP/composite → produce that node's input parameters
     *       ({@code paramsForNext} set), constrained later to the node's declared parameter names.</li>
     *   <li>no next node → produce a final summary ({@code message} set).</li>
     * </ul>
     * Honors {@link LlmNodeConfig#getModelId()} when set, else the profile Brain LLM.
     */
    private ResolverOutcome runResolver(GraphNode llmNode, String incomingEdgeType, GraphNode next,
                                        Map<String, Object> inputs, Map<String, Object> outputs,
                                        StepExecution lastStep) {
        ResolverOutcome outcome = new ResolverOutcome();
        LlmNodeConfig cfg = llmNode.getLlmConfig();
        String instruction = cfg != null && cfg.getInstruction() != null ? cfg.getInstruction() : "";
        boolean failurePath = "failure".equalsIgnoreCase(incomingEdgeType);
        boolean producesParams = !failurePath && next != null
                && "http".equalsIgnoreCase(next.getType());

        String system;
        if (failurePath) {
            system = """
                You are an error-interpretation resolver inside a tool workflow. A previous step failed.
                Read the run context and the failed step's response, then explain, in one or two plain
                sentences for a non-technical user, what went wrong and what they could do about it.
                Respond with ONLY JSON: {"message": "<explanation>"}.
                """;
        } else if (producesParams) {
            system = """
                You are a parameter-mapping resolver inside a tool workflow. Using the run context and
                prior step outputs, produce the input parameters for the NEXT step. Use EXACTLY the
                parameter names listed for the next step — do not invent, rename, or add keys. If you
                cannot determine a required value, omit it (do not fabricate).
                Respond with ONLY JSON: {"parameters": { ... }}.
                """;
        } else {
            system = """
                You are a summarizing resolver at the end of a tool workflow. Using the run context and
                step outputs, write a short, plain-language summary of what was accomplished for the user.
                Respond with ONLY JSON: {"message": "<summary>"}.
                """;
        }

        StringBuilder ctx = new StringBuilder();
        ctx.append("RUN INPUTS: ").append(safeJson(inputs)).append("\n");
        ctx.append("PRIOR STEP OUTPUTS: ").append(safeJson(outputs)).append("\n");
        if (lastStep != null) {
            ctx.append("LAST STEP: success=").append(lastStep.isSuccess())
               .append(", message=").append(nullSafe(lastStep.getMessage()))
               .append(", response=").append(safeJson(lastStep.getResponseBody())).append("\n");
        }
        if (producesParams) {
            ctx.append("NEXT STEP PARAMETERS (use these EXACT names):\n").append(describeContract(next)).append("\n");
        }
        if (!instruction.isBlank()) {
            ctx.append("RESOLVER INSTRUCTION: ").append(instruction).append("\n");
        }

        try {
            ChatModel model = modelResolver.chatByIdOrBrain(cfg != null ? cfg.getModelId() : null);
            String raw = model.call(new Prompt(List.of(
                    new SystemMessage(system),
                    new UserMessage(ctx.toString())
            ))).getResult().getOutput().getText();
            log.info("│   [EXEC] resolver '{}' ({}) → {}", llmNode.getId(),
                    failurePath ? "error" : producesParams ? "params" : "summary", truncate(raw, 200));

            Map<String, Object> json = parseJsonObject(raw);
            if (json != null) {
                Object msg = json.get("message");
                if (msg != null) outcome.message = String.valueOf(msg);
                Object params = json.get("parameters");
                if (params instanceof Map<?, ?> pm) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> typed = (Map<String, Object>) pm;
                    outcome.paramsForNext = typed;
                }
            } else if (raw != null && !raw.isBlank()) {
                // Non-JSON output: treat as a message (best-effort).
                outcome.message = raw.strip();
            }
        } catch (Exception e) {
            log.warn("│   [EXEC] resolver '{}' failed: {}", llmNode.getId(), e.getMessage());
            outcome.message = "The assistant step could not be completed: " + e.getMessage();
        }
        return outcome;
    }

    /** Keep only keys matching the next node's declared parameter names (path/query/body). */
    private Map<String, Object> constrainToContract(Map<String, Object> proposed, GraphNode next) {
        Map<String, Object> allowed = new LinkedHashMap<>();
        if (proposed == null) return allowed;
        java.util.Set<String> names = contractParamNames(next);
        proposed.forEach((k, v) -> { if (names.contains(k)) allowed.put(k, v); });
        return allowed;
    }

    /** Collect a node's declared input parameter names (from its resolved HTTP contract). */
    private java.util.Set<String> contractParamNames(GraphNode node) {
        java.util.Set<String> names = new java.util.HashSet<>();
        HttpContract c = resolveNodeContract(node);
        if (c == null) return names;
        if (c.getPathVariables() != null) c.getPathVariables().forEach(pv -> names.add(pv.getName()));
        if (c.getRequestParameters() != null) c.getRequestParameters().forEach(rp -> names.add(rp.getName()));
        if (c.getRequestBody() != null && c.getRequestBody().getFields() != null)
            c.getRequestBody().getFields().forEach(f -> names.add(f.getName()));
        return names;
    }

    /** Render a node's parameter contract as a compact list for the resolver prompt. */
    private String describeContract(GraphNode node) {
        HttpContract c = resolveNodeContract(node);
        if (c == null) return "  (unknown)";
        StringBuilder sb = new StringBuilder();
        if (c.getPathVariables() != null) c.getPathVariables().forEach(pv ->
                sb.append("  - ").append(pv.getName()).append(" (").append(pv.getType()).append(", path)\n"));
        if (c.getRequestParameters() != null) c.getRequestParameters().forEach(rp ->
                sb.append("  - ").append(rp.getName()).append(" (").append(rp.getType()).append(", query)\n"));
        if (c.getRequestBody() != null && c.getRequestBody().getFields() != null)
            c.getRequestBody().getFields().forEach(f ->
                sb.append("  - ").append(f.getName()).append(" (").append(f.getType()).append(", body)\n"));
        return sb.length() == 0 ? "  (no parameters)" : sb.toString();
    }

    private Map<String, Object> parseJsonObject(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String text = raw.strip();
        // Strip common markdown fences.
        if (text.startsWith("```")) {
            int nl = text.indexOf('\n');
            if (nl > 0) text = text.substring(nl + 1);
            if (text.endsWith("```")) text = text.substring(0, text.length() - 3);
            text = text.strip();
        }
        try {
            return aiObjectMapper.readValue(text, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            // Try to extract the first {...} block.
            int a = text.indexOf('{');
            int b = text.lastIndexOf('}');
            if (a >= 0 && b > a) {
                try {
                    return aiObjectMapper.readValue(text.substring(a, b + 1),
                            new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                } catch (Exception ignored) { /* fall through */ }
            }
            return null;
        }
    }

    private String safeJson(Object o) {
        if (o == null) return "null";
        try {
            return aiObjectMapper.writeValueAsString(o);
        } catch (Exception e) {
            return String.valueOf(o);
        }
    }

    private String nullSafe(String s) { return s == null ? "" : s; }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers (mirror CompositeToolTestRunner semantics, auth from AgentAuthContext)
    // ══════════════════════════════════════════════════════════════════════════

    private HttpHeaders buildForwardedHeaders(AgentAuthContext auth, RequestBody requestBody) {
        HttpHeaders headers = new HttpHeaders();

        String contentType = requestBody != null && requestBody.getContentType() != null
                ? requestBody.getContentType() : MediaType.APPLICATION_JSON_VALUE;
        try {
            headers.setContentType(MediaType.parseMediaType(contentType));
        } catch (Exception ignored) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }

        if (auth == null) {
            return headers;
        }
        // Replay the caller's session: accessToken cookie + identifying headers the AuthTokenFilter reads.
        if (auth.accessToken() != null && !auth.accessToken().isBlank()) {
            headers.add(HttpHeaders.COOKIE, "accessToken=" + auth.accessToken());
        }
        if (auth.xUserId() != null && !auth.xUserId().isBlank()) {
            headers.add("x-user-id", auth.xUserId());
        }
        // entityId: forward the captured value, else fall back to the user id. This mirrors
        // AuthTokenFilter's authenticated path, which sets the entity context to the user's id when
        // no explicit entityId is supplied — so tenant-scoped self-calls resolve the same context a
        // direct authenticated request would.
        String entityId = auth.entityId() != null && !auth.entityId().isBlank()
                ? auth.entityId() : auth.xUserId();
        if (entityId != null && !entityId.isBlank()) {
            headers.add("entityId", entityId);
        }
        return headers;
    }

    @SuppressWarnings("unchecked")
    private Integer mapStatus(HttpStatusMapping mapping, Object responseBody, int httpStatus) {
        if (mapping != null && mapping.getStatusField() != null && !mapping.getStatusField().isBlank()
                && responseBody instanceof Map<?, ?> map) {
            Object v = ((Map<String, Object>) map).get(mapping.getStatusField());
            if (v instanceof Number n) {
                return n.intValue();
            }
            if (v != null) {
                try {
                    return Integer.parseInt(String.valueOf(v));
                } catch (NumberFormatException ignored) {
                    // fall through
                }
            }
        }
        return httpStatus;
    }

    private boolean isSuccess(HttpStatusMapping mapping, Integer mappedStatus, int httpStatus) {
        if (mapping != null && mapping.getSuccessCodes() != null && !mapping.getSuccessCodes().isEmpty()) {
            return mappedStatus != null && mapping.getSuccessCodes().contains(mappedStatus);
        }
        return httpStatus >= 200 && httpStatus < 300;
    }

    @SuppressWarnings("unchecked")
    private Object extractData(HttpStatusMapping mapping, Object responseBody) {
        if (mapping != null && mapping.getDataField() != null && !mapping.getDataField().isBlank()
                && responseBody instanceof Map<?, ?> map) {
            return ((Map<String, Object>) map).get(mapping.getDataField());
        }
        return responseBody;
    }

    private Object safeBody(String raw) {
        return raw == null || raw.isBlank() ? null : raw;
    }
}
