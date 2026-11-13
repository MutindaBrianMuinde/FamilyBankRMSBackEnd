package co.ke.emtechhousee.emtr.ai.visualize.service;

import co.ke.emtechhousee.emtr.ai.rag.execution.AgentAuthContext;
import co.ke.emtechhousee.emtr.ai.rag.execution.ToolExecutionEngine;
import co.ke.emtechhousee.emtr.ai.rag.execution.ToolExecutionEngine.StepExecution;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.BindingRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.BindingResult;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.ExecuteBindingsRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.ExecuteBindingsResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Resolves a dashboard's data bindings by executing each referenced tool with the caller's forwarded
 * auth, returning each tool's full response envelope as the binding data.
 *
 * <p>Reuses {@link ToolExecutionEngine#execute(String, Map, AgentAuthContext)} — the same core the agent
 * uses — so atomic and composite tools, token refresh, and status mapping all behave identically. Each
 * binding is isolated: a single tool failure never aborts the others (parity with the frontend's
 * per-binding error handling), so the rest of the dashboard still renders.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class DashboardBindingService {

    private final ToolExecutionEngine executionEngine;
    private final HttpAgentAuthResolver authResolver;
    private final DashboardToolSafety toolSafety;

    public ExecuteBindingsResponse execute(ExecuteBindingsRequest request, HttpServletRequest httpRequest) {
        List<BindingResult> results = new ArrayList<>();
        if (request == null || request.getBindings() == null || request.getBindings().isEmpty()) {
            return ExecuteBindingsResponse.builder().results(results).build();
        }

        AgentAuthContext auth = authResolver.fromRequest(httpRequest);
        long t0 = System.currentTimeMillis();
        log.info("Dashboard execute-bindings: conversation={}, {} binding(s), user={}",
                request.getConversationId(), request.getBindings().size(), auth.xUserId());

        for (BindingRequest binding : request.getBindings()) {
            results.add(runBinding(binding, auth));
        }
        log.info("Dashboard execute-bindings: completed {} binding(s) in {}ms",
                results.size(), System.currentTimeMillis() - t0);
        return ExecuteBindingsResponse.builder().results(results).build();
    }

    private BindingResult runBinding(BindingRequest binding, AgentAuthContext auth) {
        String bindingId = binding != null ? binding.getBindingId() : null;
        try {
            if (binding == null || binding.getToolId() == null || binding.getToolId().isBlank()) {
                return BindingResult.builder()
                        .bindingId(bindingId).success(false)
                        .error("Binding is missing a toolId").build();
            }
            // SAFETY (P0): never execute a non-read-only tool for a dashboard binding. A dashboard
            // re-runs its bindings on every render/refresh, so a mutation here would repeatedly write
            // data. Refuse and report — defense-in-depth even if a spec slipped a write tool through.
            if (!toolSafety.isReadOnly(binding.getToolId())) {
                log.warn("Refusing dashboard binding '{}': tool '{}' is not read-only",
                        bindingId, binding.getToolId());
                return BindingResult.builder()
                        .bindingId(bindingId).success(false)
                        .error("This widget is backed by a tool that isn't read-only, so it was not run. "
                                + "Dashboards can only display data from read-only tools.")
                        .build();
            }
            Map<String, Object> params = binding.getParams() != null ? binding.getParams() : Map.of();
            long c0 = System.currentTimeMillis();
            StepExecution exec = executionEngine.execute(binding.getToolId(), params, auth);
            log.info("  ⏱ binding '{}' tool '{}' → success={} in {}ms",
                    bindingId, binding.getToolId(), exec.isSuccess(), System.currentTimeMillis() - c0);
            return BindingResult.builder()
                    .bindingId(bindingId)
                    .success(exec.isSuccess())
                    // Decision: widgets map against the FULL response envelope (e.g. result.summary.*),
                    // so return responseBody, not the extracted data field.
                    .data(exec.getResponseBody())
                    .error(exec.isSuccess() ? null : exec.getMessage())
                    .build();
        } catch (Exception e) {
            log.warn("Binding '{}' (tool '{}') failed: {}", bindingId,
                    binding != null ? binding.getToolId() : null, e.getMessage());
            return BindingResult.builder()
                    .bindingId(bindingId).success(false)
                    .error(e.getMessage() != null ? e.getMessage() : "Tool execution failed")
                    .build();
        }
    }
}
