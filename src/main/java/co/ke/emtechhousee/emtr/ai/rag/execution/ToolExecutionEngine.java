package co.ke.emtechhousee.emtr.ai.rag.execution;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CanvasGraph;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CompositeToolDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphEdge;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.InlineHttpConfig;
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
            return executeComposite(composite.get(), parameters, liveAuth);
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
        String compositeId = composite.getCompositeToolId();
        Map<String, Object> inputs = new HashMap<>(parameters != null ? parameters : Map.of());
        log.info("┌─ [EXEC] Composite tool requested: toolId='{}' ({})", compositeId, composite.getName());

        if (!composite.isEnabled()) {
            log.info("└─ [EXEC] Aborted: composite '{}' disabled", compositeId);
            return StepExecution.builder().toolId(compositeId).success(false)
                    .message("Tool '" + compositeId + "' is disabled and cannot be executed.").build();
        }

        CanvasGraph graph = composite.getGraph();
        try {
            compositeToolService.validateGraph(graph);
        } catch (IllegalArgumentException e) {
            log.warn("└─ [EXEC] Composite '{}' graph invalid: {}", compositeId, e.getMessage());
            return StepExecution.builder().toolId(compositeId).success(false)
                    .message("This tool's definition is invalid: " + e.getMessage()).build();
        }

        Map<String, GraphNode> byId = new HashMap<>();
        for (GraphNode n : graph.getNodes()) byId.put(n.getId(), n);

        GraphNode current = compositeToolService.firstOperationalNode(graph);
        int executed = 0;
        int httpNodes = 0;
        boolean overallSuccess = true;
        StepExecution lastHttp = null;

        while (current != null && executed < MAX_GRAPH_NODES) {
            String type = current.getType() == null ? "" : current.getType().toLowerCase(Locale.ROOT);
            if ("end".equals(type)) break;

            boolean stepOk = true;
            if ("http".equals(type)) {
                httpNodes++;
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
                executed++;
            } else if ("llm".equals(type)) {
                // LLM resolver not executed here (parity with the current test-runner behavior).
                log.info("│   [EXEC] composite '{}' LLM node '{}' passed through", compositeId, current.getId());
                executed++;
            } else {
                // start/unknown — skip to next.
                current = nextNode(graph, byId, current, true);
                continue;
            }

            // Follow the success/failure edge; apply any request.* bindings to feed the next node.
            GraphNode next = nextNode(graph, byId, current, stepOk);
            applyRequestBindings(graph, current, next, inputs);
            current = next;
            if (!stepOk) break; // stop after a failed node (its failure edge, if any, already chosen)
        }

        if (httpNodes == 0 && lastHttp == null) {
            log.info("└─ [EXEC] Composite '{}' had no HTTP nodes to execute", compositeId);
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
     * Apply deterministic {@code request.<field>} edge bindings from the traversed edge onto the
     * shared inputs so the next node can read them. Output-chaining bindings
     * ({@code <toolId>.output.<field>}) are a later enhancement and are ignored here.
     */
    private void applyRequestBindings(CanvasGraph graph, GraphNode from, GraphNode to, Map<String, Object> inputs) {
        if (to == null || graph.getEdges() == null) return;
        for (GraphEdge e : graph.getEdges()) {
            if (from.getId().equals(e.getSourceNodeId()) && to.getId().equals(e.getTargetNodeId())
                    && e.getBindings() != null) {
                e.getBindings().forEach((targetParam, ref) -> {
                    if (ref != null && ref.startsWith("request.")) {
                        String field = ref.substring("request.".length());
                        if (inputs.containsKey(field)) {
                            inputs.put(targetParam, inputs.get(field));
                        }
                    }
                });
            }
        }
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
