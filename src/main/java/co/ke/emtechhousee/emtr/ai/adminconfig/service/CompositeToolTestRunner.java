package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.HttpStatusMapping;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.PathVariable;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestParameter;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToolDefinitionDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.*;

/**
 * Executes a canvas graph as a live test ("Test Tool Pipeline"), Phase 3 helper.
 *
 * <p>Each HTTP node results in a real call to the application's own endpoint. Critically, the call
 * is made using the requesting user's own auth context — the incoming request's {@code accessToken}
 * cookie plus {@code x-user-id} and {@code entityId} headers are forwarded verbatim, so the existing
 * authz layer applies to test runs exactly as it would to a real agent call. No service account is
 * used anywhere.
 *
 * <p>LLM nodes are represented as INFO steps here (the resolver runs in Phase 5/6); the test focuses
 * on verifying endpoint wiring and parameter binding with the provided inputs.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class CompositeToolTestRunner {

    private final CompositeToolService compositeToolService;
    private final ToolDefinitionService toolDefinitionService;
    private final RestTemplate aiRestTemplate;
    private final co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver modelResolver;
    private final com.fasterxml.jackson.databind.ObjectMapper aiObjectMapper;

    @Value("${server.port:3324}")
    private int serverPort;

    private static final int HARD_STEP_CAP = 25;

    public TestRunResponse run(TestRunRequest request, HttpServletRequest incoming) {
        CanvasGraph graph = request.getGraph();
        List<TestStepResult> steps = new ArrayList<>();

        try {
            compositeToolService.validateGraph(graph);
        } catch (IllegalArgumentException e) {
            return TestRunResponse.builder()
                    .success(false)
                    .message(e.getMessage())
                    .steps(steps)
                    .build();
        }

        Map<String, Object> inputs = new LinkedHashMap<>(request.getInputs() != null ? request.getInputs() : Map.of());
        int cap = request.getMaxSteps() != null ? Math.min(request.getMaxSteps(), HARD_STEP_CAP) : HARD_STEP_CAP;

        // A WalkState threads the shared step counter and the pause signal through the recursion.
        WalkState ws = new WalkState(cap);
        // Seed a resume, if this is a 'proceed' after a prior paused response.
        TestResumeState resume = request.getResumeState();

        boolean overallSuccess = walkGraph(graph, inputs, request.getContext(), incoming, steps,
                new java.util.HashSet<>(), 1, ws, resume);

        if (ws.paused != null) {
            return TestRunResponse.builder()
                    .success(false)
                    .paused(true)
                    .message(ws.paused.getPrompt())
                    .steps(steps)
                    .pendingConfirmation(ws.paused)
                    .resumeState(ws.resumeState)
                    .build();
        }

        return TestRunResponse.builder()
                .success(overallSuccess)
                .message(overallSuccess ? "Pipeline test completed" : "Pipeline test completed with failures")
                .steps(steps)
                .build();
    }

    /** Mutable carrier for the shared step counter + a pause signal across nested graph walks. */
    private static class WalkState {
        int executed = 0;
        final int cap;
        TestPendingConfirmation paused;      // non-null once a pause is triggered
        TestResumeState resumeState;         // snapshot to resume from (set with `paused`)
        WalkState(int cap) { this.cap = cap; }
        boolean capReached() { return executed >= cap; }
    }

    /**
     * Walk one graph, appending a step per node. Composite reference nodes recurse into the
     * referenced tool's graph (bounded by a visited-set for cycle safety + a depth cap), so the
     * test preview reflects nested execution exactly as the live engine runs it. Returns whether
     * every executed step succeeded. {@code counter[0]} is a shared executed-step counter honoring
     * the hard cap across nested graphs.
     */
    private boolean walkGraph(CanvasGraph graph, Map<String, Object> inputs, String context,
                              HttpServletRequest incoming, List<TestStepResult> steps,
                              java.util.Set<String> visited, int depth, WalkState ws, TestResumeState resume) {
        Map<String, GraphNode> byId = new HashMap<>();
        for (GraphNode n : graph.getNodes()) byId.put(n.getId(), n);

        // Per-step outputs for output-chaining bindings + resolver context (keyed by node ref).
        Map<String, Object> outputs = new LinkedHashMap<>();
        // Track resolver-inferred input keys to drive the pause decision (parity with live engine).
        java.util.Set<String> inferredKeys = new java.util.HashSet<>();

        GraphNode current;
        String incomingEdgeType = "success";
        boolean overallSuccess = true;
        TestStepResult lastResult = null;
        boolean resumingHere = resume != null && resume.getPendingNodeId() != null
                && byId.containsKey(resume.getPendingNodeId());
        if (resumingHere) {
            if (resume.getAccumulatedOutputs() != null) outputs.putAll(resume.getAccumulatedOutputs());
            if (resume.getConfirmedInputs() != null) inputs.putAll(resume.getConfirmedInputs());
            current = byId.get(resume.getPendingNodeId());
        } else {
            current = compositeToolService.firstOperationalNode(graph);
        }

        while (current != null && !ws.capReached()) {
            String type = current.getType() == null ? "" : current.getType().toLowerCase(Locale.ROOT);
            if ("end".equals(type)) break;

            // PAUSE DECISION before an HTTP node (unless it's the just-resumed node).
            if ("http".equals(type) && !compositeToolService.isCompositeReference(current)
                    && !(resumingHere && current.getId().equals(resume.getPendingNodeId()))) {
                TestPendingConfirmation pc = testPauseDecision(current, inputs, inferredKeys, outputs);
                if (pc != null) {
                    ws.paused = pc;
                    ws.resumeState = TestResumeState.builder()
                            .pendingNodeId(current.getId())
                            .confirmedInputs(pc.getProposedInputs())
                            .accumulatedOutputs(new LinkedHashMap<>(outputs))
                            .depth(depth)
                            .build();
                    return false; // stop the whole walk; run() surfaces the pause
                }
            }
            resumingHere = false;

            boolean stepSucceeded;
            if ("llm".equals(type)) {
                GraphNode next = nextNode(graph, byId, current, true);
                TestStepResult r = runResolverNode(current, incomingEdgeType, next, inputs, outputs, lastResult, inferredKeys);
                steps.add(r);
                ws.executed++;
                lastResult = r;
                if ("failure".equalsIgnoreCase(incomingEdgeType)) {
                    return false;
                }
                incomingEdgeType = "success";
                current = next;
                continue;
            } else if ("http".equals(type)) {
                if (compositeToolService.isCompositeReference(current)) {
                    stepSucceeded = runCompositeRefNode(current, inputs, context, incoming, steps, visited, depth, ws);
                    if (ws.paused != null) return false; // nested pause bubbled up
                    lastResult = steps.isEmpty() ? null : steps.get(steps.size() - 1);
                } else {
                    TestStepResult result = runHttpNode(current, inputs, incoming);
                    steps.add(result);
                    ws.executed++;
                    lastResult = result;
                    outputs.put(refOf(current), result.getResponseBody());
                    stepSucceeded = "SUCCESS".equals(result.getStatus()) || "INFO".equals(result.getStatus());
                }
                if (!stepSucceeded) overallSuccess = false;
            } else {
                current = nextNode(graph, byId, current, true);
                incomingEdgeType = "success";
                continue;
            }

            GraphNode next = nextNode(graph, byId, current, stepSucceeded);
            applyBindings(graph, current, next, inputs, outputs, inferredKeys);
            incomingEdgeType = stepSucceeded ? "success" : "failure";
            current = next;
            if (!stepSucceeded && (current == null || !"llm".equalsIgnoreCase(current.getType()))) {
                break;
            }
        }
        return overallSuccess;
    }

    /**
     * Test-side pause decision, mirroring {@code ToolExecutionEngine.pauseDecision}: pause when any
     * REQUIRED param of the node is resolver-inferred or missing (no value / declared default).
     */
    private TestPendingConfirmation testPauseDecision(GraphNode node, Map<String, Object> inputs,
                                                      java.util.Set<String> inferredKeys, Map<String, Object> outputs) {
        InlineHttpConfig c = resolveHttpConfig(node);
        if (c == null) return null;
        List<String> inferred = new ArrayList<>();
        List<String> missing = new ArrayList<>();

        java.util.function.BiConsumer<String, Boolean> check = (name, required) -> {
            if (name == null || name.isBlank()) return;
            boolean present = inputs.containsKey(name) && inputs.get(name) != null;
            if (inferredKeys.contains(name)) inferred.add(name);
            else if (required && !present) missing.add(name);
        };
        if (c.getPathVariables() != null) c.getPathVariables().forEach(pv -> {
            boolean hasDefault = pv.getDefaultValue() != null && !pv.getDefaultValue().isBlank();
            check.accept(pv.getName(), pv.isRequired() && !hasDefault);
        });
        if (c.getRequestParameters() != null) c.getRequestParameters().forEach(rp -> {
            boolean hasDefault = rp.getDefaultValue() != null && !rp.getDefaultValue().isBlank();
            check.accept(rp.getName(), rp.isRequired() && !hasDefault);
        });
        if (c.getRequestBody() != null && c.getRequestBody().getFields() != null)
            c.getRequestBody().getFields().forEach(f -> {
                boolean hasDefault = f.getDefaultValue() != null && !f.getDefaultValue().isBlank();
                check.accept(f.getName(), f.isRequired() && !hasDefault);
            });

        if (inferred.isEmpty() && missing.isEmpty()) return null;

        String label = node.getLabel() != null ? node.getLabel() : node.getId();
        String prompt = !missing.isEmpty()
                ? ("Before running \"" + label + "\", still needed: " + String.join(", ", missing)
                   + (inferred.isEmpty() ? "." : "; confirm: " + String.join(", ", inferred) + "."))
                : ("Inferred inputs for \"" + label + "\": " + String.join(", ", inferred) + ". Proceed?");

        java.util.Set<String> names = contractParamNames(node);
        Map<String, Object> proposed = new LinkedHashMap<>();
        for (String n : names) if (inputs.containsKey(n)) proposed.put(n, inputs.get(n));

        return TestPendingConfirmation.builder()
                .pendingNodeId(node.getId())
                .pendingNodeLabel(label)
                .proposedInputs(proposed)
                .inferredParams(inferred)
                .missingParams(missing)
                .prompt(prompt)
                .build();
    }

    /** Stable reference token for a node: its toolRef if set, else its node id. */
    private String refOf(GraphNode node) {
        return node.getToolRef() != null && !node.getToolRef().isBlank() ? node.getToolRef().trim() : node.getId();
    }

    /**
     * Apply deterministic edge bindings ({@code request.<field>} and {@code <ref>.output.<field>})
     * onto inputs so the next node reads them — parity with the live engine.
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
                        if (inferredKeys != null) inferredKeys.remove(targetParam);
                    }
                });
            }
        }
    }

    private Object resolveBindingRef(String ref, Map<String, Object> inputs, Map<String, Object> outputs) {
        if (ref == null || ref.isBlank()) return null;
        if (ref.startsWith("request.")) return inputs.get(ref.substring("request.".length()));
        int marker = ref.indexOf(".output.");
        if (marker > 0) {
            String sourceRef = ref.substring(0, marker);
            String field = ref.substring(marker + ".output.".length());
            return readField(outputs.get(sourceRef), field);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Object readField(Object source, String path) {
        if (source == null || path == null || path.isBlank()) return null;
        Object cur = source;
        for (String seg : path.split("\\.")) {
            if (cur instanceof Map<?, ?> m) cur = ((Map<String, Object>) m).get(seg);
            else return null;
            if (cur == null) return null;
        }
        return cur;
    }

    /**
     * Execute a composite-reference node by walking the referenced tool's sub-graph. Emits a
     * bracketing INFO step, then the sub-graph's steps, honoring cycle + depth guards.
     */
    private boolean runCompositeRefNode(GraphNode node, Map<String, Object> inputs, String context,
                                        HttpServletRequest incoming, List<TestStepResult> steps,
                                        java.util.Set<String> visited, int depth, WalkState ws) {
        String ref = node.getToolRef();
        String label = node.getLabel() != null ? node.getLabel() : ref;

        if (depth > CompositeToolService.MAX_COMPOSITE_DEPTH) {
            steps.add(infoStep(node, "Nested too deeply (max " + CompositeToolService.MAX_COMPOSITE_DEPTH + ") — not expanded.", "FAILED"));
            ws.executed++;
            return false;
        }
        if (visited.contains(ref)) {
            steps.add(infoStep(node, "Reference cycle detected on '" + ref + "' — not expanded.", "FAILED"));
            ws.executed++;
            return false;
        }
        var subOpt = compositeToolService.getByCompositeToolId(ref);
        if (subOpt.isEmpty()) {
            steps.add(infoStep(node, "Referenced tool '" + ref + "' not found.", "FAILED"));
            ws.executed++;
            return false;
        }
        CompositeToolDto sub = subOpt.get();
        if (!sub.isEnabled()) {
            steps.add(infoStep(node, "Referenced tool '" + ref + "' is disabled.", "FAILED"));
            ws.executed++;
            return false;
        }
        CanvasGraph subGraph = sub.getGraph();
        if (subGraph == null || subGraph.getNodes() == null || subGraph.getNodes().isEmpty()) {
            steps.add(infoStep(node, "Referenced tool '" + ref + "' has no steps.", "FAILED"));
            ws.executed++;
            return false;
        }

        steps.add(infoStep(node, "▼ Entering composite tool '" + ref + "' (" + sub.getName() + ")", "INFO"));
        ws.executed++;
        visited.add(ref);
        boolean ok = walkGraph(subGraph, inputs, context, incoming, steps, visited, depth + 1, ws, null);
        visited.remove(ref);
        return ok;
    }

    private TestStepResult infoStep(GraphNode node, String message, String status) {
        return TestStepResult.builder()
                .nodeId(node.getId()).nodeType("http")
                .label(node.getLabel() != null ? node.getLabel() : "Composite tool")
                .status(status)
                .message(message)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Node execution
    // ══════════════════════════════════════════════════════════════════════════

    private TestStepResult runResolverNode(GraphNode node, String incomingEdgeType, GraphNode next,
                                           Map<String, Object> inputs, Map<String, Object> outputs,
                                           TestStepResult lastResult, java.util.Set<String> inferredKeys) {
        LlmNodeConfig cfg = node.getLlmConfig();
        String instruction = cfg != null && cfg.getInstruction() != null ? cfg.getInstruction() : "";
        boolean failurePath = "failure".equalsIgnoreCase(incomingEdgeType);
        boolean producesParams = !failurePath && next != null && "http".equalsIgnoreCase(next.getType());
        String label = node.getLabel() != null ? node.getLabel() : "LLM Resolver";

        String system;
        if (failurePath) {
            system = "You are an error-interpretation resolver. A prior step failed. Using the run context and "
                    + "the failed response, explain in 1-2 plain sentences what went wrong. Respond ONLY as JSON: {\"message\":\"...\"}.";
        } else if (producesParams) {
            system = "You are a parameter-mapping resolver. Using run context and prior outputs, produce the NEXT step's "
                    + "parameters using EXACTLY the listed names (no invented/renamed keys; omit unknowns). Respond ONLY as JSON: {\"parameters\":{...}}.";
        } else {
            system = "You are a summarizing resolver at the end of a workflow. Summarize what was accomplished for the user. "
                    + "Respond ONLY as JSON: {\"message\":\"...\"}.";
        }

        StringBuilder ctx = new StringBuilder();
        ctx.append("RUN INPUTS: ").append(safeJson(inputs)).append("\n");
        ctx.append("PRIOR STEP OUTPUTS: ").append(safeJson(outputs)).append("\n");
        if (lastResult != null) {
            ctx.append("LAST STEP: status=").append(lastResult.getStatus())
               .append(", message=").append(lastResult.getMessage() == null ? "" : lastResult.getMessage())
               .append(", response=").append(safeJson(lastResult.getResponseBody())).append("\n");
        }
        if (producesParams) {
            ctx.append("NEXT STEP PARAMETERS (use these EXACT names):\n").append(describeContract(next)).append("\n");
        }
        if (!instruction.isBlank()) ctx.append("RESOLVER INSTRUCTION: ").append(instruction).append("\n");

        TestStepResult.TestStepResultBuilder rb = TestStepResult.builder()
                .nodeId(node.getId()).nodeType("llm").label(label);

        try {
            var model = modelResolver.chatByIdOrBrain(cfg != null ? cfg.getModelId() : null);
            String raw = model.call(new org.springframework.ai.chat.prompt.Prompt(java.util.List.of(
                    new org.springframework.ai.chat.messages.SystemMessage(system),
                    new org.springframework.ai.chat.messages.UserMessage(ctx.toString())
            ))).getResult().getOutput().getText();

            Map<String, Object> json = parseJsonObject(raw);
            String message = json != null && json.get("message") != null ? String.valueOf(json.get("message"))
                    : (raw != null ? raw.strip() : "");
            if (producesParams && json != null && json.get("parameters") instanceof Map<?, ?> pm) {
                @SuppressWarnings("unchecked")
                Map<String, Object> typed = (Map<String, Object>) pm;
                Map<String, Object> allowed = constrainToContract(typed, next);
                inputs.putAll(allowed);
                if (inferredKeys != null) inferredKeys.addAll(allowed.keySet());
                message = "Mapped next-step parameters: " + safeJson(allowed);
            }
            return rb.status(failurePath ? "FAILED" : "INFO")
                    .message(message == null || message.isBlank()
                            ? "Resolver produced no output." : message)
                    .build();
        } catch (Exception e) {
            log.warn("Test-run resolver node failed: {}", e.getMessage());
            return rb.status("FAILED").message("Resolver failed: " + e.getMessage()).build();
        }
    }

    private Map<String, Object> constrainToContract(Map<String, Object> proposed, GraphNode next) {
        Map<String, Object> allowed = new LinkedHashMap<>();
        if (proposed == null) return allowed;
        java.util.Set<String> names = contractParamNames(next);
        proposed.forEach((k, v) -> { if (names.contains(k)) allowed.put(k, v); });
        return allowed;
    }

    private java.util.Set<String> contractParamNames(GraphNode node) {
        java.util.Set<String> names = new java.util.HashSet<>();
        InlineHttpConfig c = resolveHttpConfig(node);
        if (c == null) return names;
        if (c.getPathVariables() != null) c.getPathVariables().forEach(pv -> names.add(pv.getName()));
        if (c.getRequestParameters() != null) c.getRequestParameters().forEach(rp -> names.add(rp.getName()));
        if (c.getRequestBody() != null && c.getRequestBody().getFields() != null)
            c.getRequestBody().getFields().forEach(f -> names.add(f.getName()));
        return names;
    }

    private String describeContract(GraphNode node) {
        InlineHttpConfig c = resolveHttpConfig(node);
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
        if (text.startsWith("```")) {
            int nl = text.indexOf('\n');
            if (nl > 0) text = text.substring(nl + 1);
            if (text.endsWith("```")) text = text.substring(0, text.length() - 3);
            text = text.strip();
        }
        try {
            return aiObjectMapper.readValue(text, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            int a = text.indexOf('{'); int b = text.lastIndexOf('}');
            if (a >= 0 && b > a) {
                try {
                    return aiObjectMapper.readValue(text.substring(a, b + 1),
                            new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                } catch (Exception ignored) { /* fall */ }
            }
            return null;
        }
    }

    private String safeJson(Object o) {
        if (o == null) return "null";
        try { return aiObjectMapper.writeValueAsString(o); } catch (Exception e) { return String.valueOf(o); }
    }

    private TestStepResult runHttpNode(GraphNode node, Map<String, Object> inputs, HttpServletRequest incoming) {
        // Resolve the HTTP contract, either inline or from a referenced atomic tool.
        InlineHttpConfig cfg = resolveHttpConfig(node);
        String label = node.getLabel() != null ? node.getLabel() : "HTTP Node";

        if (cfg == null || cfg.getEndpoint() == null || cfg.getEndpoint().isBlank()) {
            return TestStepResult.builder()
                    .nodeId(node.getId()).nodeType("http").label(label)
                    .status("FAILED")
                    .message("HTTP node has no resolvable endpoint")
                    .build();
        }

        ToolDefinition.HttpMethod method = cfg.getHttpMethod() != null ? cfg.getHttpMethod() : ToolDefinition.HttpMethod.GET;

        // 1) Substitute path variables from inputs (or declared defaults).
        String path = cfg.getEndpoint();
        if (cfg.getPathVariables() != null) {
            for (PathVariable pv : cfg.getPathVariables()) {
                Object val = inputs.get(pv.getName());
                if (val == null && pv.getDefaultValue() != null && !pv.getDefaultValue().isBlank()) {
                    val = pv.getDefaultValue();
                }
                if (val != null) {
                    path = path.replace("{" + pv.getName() + "}", String.valueOf(val));
                }
            }
        }

        // 2) Build the URL with query parameters from inputs.
        String baseUrl = "http://localhost:" + serverPort;
        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromHttpUrl(baseUrl + path);
        if (cfg.getRequestParameters() != null) {
            for (RequestParameter rp : cfg.getRequestParameters()) {
                Object val = inputs.containsKey(rp.getName()) ? inputs.get(rp.getName())
                        : (rp.getDefaultValue() != null && !rp.getDefaultValue().isBlank() ? rp.getDefaultValue() : null);
                if (val != null) {
                    uriBuilder.queryParam(rp.getName(), val);
                }
            }
        }
        String resolvedUrl = uriBuilder.toUriString();

        // 3) Build the request body from inputs (only declared fields, or their declared defaults).
        Object body = null;
        if (cfg.getRequestBody() != null && cfg.getRequestBody().getFields() != null
                && !cfg.getRequestBody().getFields().isEmpty()) {
            Map<String, Object> payload = new LinkedHashMap<>();
            cfg.getRequestBody().getFields().forEach(f -> {
                if (inputs.containsKey(f.getName())) {
                    payload.put(f.getName(), inputs.get(f.getName()));
                } else if (f.getDefaultValue() != null && !f.getDefaultValue().isBlank()) {
                    payload.put(f.getName(), f.getDefaultValue());
                }
            });
            body = payload;
        }

        // 4) Forward the caller's auth context (cookies + identifying headers).
        HttpHeaders headers = buildForwardedHeaders(incoming, cfg.getRequestBody());

        HttpEntity<Object> entity = new HttpEntity<>(body, headers);
        HttpMethod springMethod = HttpMethod.valueOf(method.name());

        TestStepResult.TestStepResultBuilder rb = TestStepResult.builder()
                .nodeId(node.getId()).nodeType("http").label(label)
                .httpMethod(method.name())
                .resolvedUrl(resolvedUrl)
                .requestPayload(body);

        try {
            ResponseEntity<Object> response = aiRestTemplate.exchange(resolvedUrl, springMethod, entity, Object.class);
            int httpStatus = response.getStatusCode().value();
            Object responseBody = response.getBody();
            Integer mapped = mapStatus(cfg.getHttpStatusMapping(), responseBody, httpStatus);
            boolean ok = isSuccess(cfg.getHttpStatusMapping(), mapped, httpStatus);

            return rb.httpStatus(httpStatus)
                    .mappedStatus(mapped)
                    .responseBody(responseBody)
                    .status(ok ? "SUCCESS" : "FAILED")
                    .message(ok ? "Call succeeded" : "Call returned a non-success status")
                    .build();
        } catch (HttpStatusCodeException e) {
            int httpStatus = e.getStatusCode().value();
            Object responseBody = safeBody(e.getResponseBodyAsString());
            return rb.httpStatus(httpStatus)
                    .responseBody(responseBody)
                    .status("FAILED")
                    .message("HTTP error " + httpStatus)
                    .build();
        } catch (Exception e) {
            log.warn("Test-run HTTP node failed: {}", e.getMessage());
            return rb.status("FAILED")
                    .message("Request failed: " + e.getMessage())
                    .build();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private InlineHttpConfig resolveHttpConfig(GraphNode node) {
        boolean isReference = "reference".equalsIgnoreCase(node.getHttpMode())
                || (node.getToolRef() != null && !node.getToolRef().isBlank() && node.getHttp() == null);

        if (isReference && node.getToolRef() != null) {
            Optional<ToolDefinitionDto> tool = toolDefinitionService.getByToolId(node.getToolRef());
            if (tool.isPresent()) {
                ToolDefinitionDto t = tool.get();
                return InlineHttpConfig.builder()
                        .httpMethod(t.getHttpMethod())
                        .endpoint(t.getEndpoint())
                        .pathVariables(t.getPathVariables())
                        .requestParameters(t.getRequestParameters())
                        .requestBody(t.getRequestBody())
                        .responseSchema(t.getResponseSchema())
                        .httpStatusMapping(t.getHttpStatusMapping())
                        .build();
            }
            return null;
        }
        return node.getHttp();
    }

    private HttpHeaders buildForwardedHeaders(HttpServletRequest incoming, co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestBody requestBody) {
        HttpHeaders headers = new HttpHeaders();

        // Content type from the declared request body, defaulting to JSON.
        String contentType = requestBody != null && requestBody.getContentType() != null
                ? requestBody.getContentType() : MediaType.APPLICATION_JSON_VALUE;
        try {
            headers.setContentType(MediaType.parseMediaType(contentType));
        } catch (Exception ignored) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }

        if (incoming == null) {
            return headers;
        }

        // Forward the auth cookie(s) so the self-call carries the caller's session.
        Cookie[] cookies = incoming.getCookies();
        if (cookies != null && cookies.length > 0) {
            StringBuilder cookieHeader = new StringBuilder();
            for (Cookie c : cookies) {
                if (cookieHeader.length() > 0) cookieHeader.append("; ");
                cookieHeader.append(c.getName()).append('=').append(c.getValue());
            }
            headers.add(HttpHeaders.COOKIE, cookieHeader.toString());
        }

        // Forward identifying headers required by AuthTokenFilter.
        copyHeader(incoming, headers, "x-user-id");
        copyHeader(incoming, headers, "entityId");
        copyHeader(incoming, headers, HttpHeaders.AUTHORIZATION);

        return headers;
    }

    private void copyHeader(HttpServletRequest incoming, HttpHeaders headers, String name) {
        String value = incoming.getHeader(name);
        if (value != null && !value.isBlank()) {
            headers.add(name, value);
        }
    }

    /**
     * Choose the next node by following the success/failure edge of the current node.
     */
    private GraphNode nextNode(CanvasGraph graph, Map<String, GraphNode> byId, GraphNode current, boolean succeeded) {
        if (graph.getEdges() == null) return null;
        String desired = succeeded ? "success" : "failure";

        // Prefer the edge matching the outcome; fall back to any outgoing edge.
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

    private Object safeBody(String raw) {
        return raw == null || raw.isBlank() ? null : raw;
    }
}
