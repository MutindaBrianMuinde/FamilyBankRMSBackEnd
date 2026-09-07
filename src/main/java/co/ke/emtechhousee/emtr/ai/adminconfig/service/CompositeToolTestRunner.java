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

        Map<String, GraphNode> byId = new HashMap<>();
        for (GraphNode n : graph.getNodes()) {
            byId.put(n.getId(), n);
        }

        Map<String, Object> inputs = request.getInputs() != null ? request.getInputs() : Map.of();

        int cap = request.getMaxSteps() != null ? Math.min(request.getMaxSteps(), HARD_STEP_CAP) : HARD_STEP_CAP;

        GraphNode current = compositeToolService.firstOperationalNode(graph);
        int executed = 0;
        boolean overallSuccess = true;

        while (current != null && executed < cap) {
            String type = current.getType() == null ? "" : current.getType().toLowerCase(Locale.ROOT);

            if ("end".equals(type)) {
                break;
            }

            TestStepResult result;
            if ("llm".equals(type)) {
                result = runLlmNode(current, request.getContext());
            } else if ("http".equals(type)) {
                result = runHttpNode(current, inputs, incoming);
            } else {
                // start or unknown — skip
                current = nextNode(graph, byId, current, true);
                continue;
            }

            steps.add(result);
            executed++;

            boolean stepSucceeded = "SUCCESS".equals(result.getStatus()) || "INFO".equals(result.getStatus());
            if (!stepSucceeded) {
                overallSuccess = false;
            }

            current = nextNode(graph, byId, current, stepSucceeded);
        }

        return TestRunResponse.builder()
                .success(overallSuccess)
                .message(overallSuccess ? "Pipeline test completed" : "Pipeline test completed with failures")
                .steps(steps)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Node execution
    // ══════════════════════════════════════════════════════════════════════════

    private TestStepResult runLlmNode(GraphNode node, String context) {
        String instruction = node.getLlmConfig() != null ? node.getLlmConfig().getInstruction() : null;
        String msg = "LLM Resolver node (not executed in test) — receives full run context"
                + (context != null && !context.isBlank() ? " and provided context" : "")
                + (instruction != null && !instruction.isBlank() ? "; instruction: " + instruction : "");
        return TestStepResult.builder()
                .nodeId(node.getId())
                .nodeType("llm")
                .label(node.getLabel() != null ? node.getLabel() : "LLM Resolver")
                .status("INFO")
                .message(msg)
                .build();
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
