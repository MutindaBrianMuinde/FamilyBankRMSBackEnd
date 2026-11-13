package co.ke.emtechhousee.emtr.ai.visualize;

import co.ke.emtechhousee.emtr.ai.rag.execution.AgentAuthContext;
import co.ke.emtechhousee.emtr.ai.rag.execution.ToolExecutionEngine;
import co.ke.emtechhousee.emtr.ai.rag.execution.ToolExecutionEngine.StepExecution;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.BindingRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.ExecuteBindingsRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.ExecuteBindingsResponse;
import co.ke.emtechhousee.emtr.ai.visualize.service.DashboardBindingService;
import co.ke.emtechhousee.emtr.ai.visualize.service.DashboardToolSafety;
import co.ke.emtechhousee.emtr.ai.visualize.service.HttpAgentAuthResolver;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Verifies execute-bindings returns the FULL response envelope as binding data (per the agreed
 * contract) and isolates per-binding failures so one failing tool never aborts the rest.
 */
class DashboardBindingServiceTests {

    private final ToolExecutionEngine engine = mock(ToolExecutionEngine.class);
    private final HttpAgentAuthResolver authResolver = mock(HttpAgentAuthResolver.class);
    private final DashboardToolSafety toolSafety = mock(DashboardToolSafety.class);
    private final DashboardBindingService service =
            new DashboardBindingService(engine, authResolver, toolSafety);

    private BindingRequest binding(String id, String toolId) {
        return BindingRequest.builder().bindingId(id).toolId(toolId).params(Map.of()).build();
    }

    @Test
    void returnsFullResponseEnvelopeAsData() {
        when(authResolver.fromRequest(any())).thenReturn(new AgentAuthContext(null, null, "alice", null));
        when(toolSafety.isReadOnly(any())).thenReturn(true);
        Map<String, Object> envelope = Map.of(
                "success", true,
                "result", Map.of("summary", Map.of("matched", Map.of("count", 42))),
                "code", 200);
        when(engine.execute(eq("getDashboardAnalytics"), any(), any()))
                .thenReturn(StepExecution.builder()
                        .toolId("getDashboardAnalytics").success(true)
                        .responseBody(envelope)
                        // data (extracted field) deliberately differs — must NOT be returned
                        .data(Map.of("summary", "ignored"))
                        .build());

        ExecuteBindingsRequest req = ExecuteBindingsRequest.builder()
                .conversationId("c1")
                .bindings(List.of(binding("b1", "getDashboardAnalytics")))
                .build();

        ExecuteBindingsResponse resp = service.execute(req, null);

        assertEquals(1, resp.getResults().size());
        var r = resp.getResults().get(0);
        assertTrue(r.isSuccess());
        assertEquals(envelope, r.getData(), "data must be the full response envelope, not the extracted field");
        assertNull(r.getError());
    }

    @Test
    void isolatesPerBindingFailures() {
        when(authResolver.fromRequest(any())).thenReturn(new AgentAuthContext(null, null, "alice", null));
        when(toolSafety.isReadOnly(any())).thenReturn(true);
        when(engine.execute(eq("good"), any(), any()))
                .thenReturn(StepExecution.builder().toolId("good").success(true)
                        .responseBody(Map.of("result", 1)).build());
        // A tool that reports failure (engine returns success=false, never throws)
        when(engine.execute(eq("softFail"), any(), any()))
                .thenReturn(StepExecution.builder().toolId("softFail").success(false)
                        .message("endpoint returned 404").build());
        // A tool whose execution throws
        when(engine.execute(eq("boom"), any(), any()))
                .thenThrow(new RuntimeException("kaboom"));

        ExecuteBindingsRequest req = ExecuteBindingsRequest.builder()
                .bindings(List.of(binding("b1", "good"), binding("b2", "softFail"), binding("b3", "boom")))
                .build();

        ExecuteBindingsResponse resp = service.execute(req, null);

        assertEquals(3, resp.getResults().size());
        assertTrue(resp.getResults().get(0).isSuccess());
        assertFalse(resp.getResults().get(1).isSuccess());
        assertEquals("endpoint returned 404", resp.getResults().get(1).getError());
        assertFalse(resp.getResults().get(2).isSuccess());
        assertEquals("kaboom", resp.getResults().get(2).getError());
    }

    @Test
    void nonReadOnlyToolIsRefused_neverExecuted() {
        when(authResolver.fromRequest(any())).thenReturn(new AgentAuthContext(null, null, "alice", null));
        // create_subsidiary is a POST/mutation tool — rendering a dashboard must NEVER run it.
        when(toolSafety.isReadOnly("create_subsidiary")).thenReturn(false);

        ExecuteBindingsRequest req = ExecuteBindingsRequest.builder()
                .bindings(List.of(binding("b1", "create_subsidiary")))
                .build();

        ExecuteBindingsResponse resp = service.execute(req, null);

        assertEquals(1, resp.getResults().size());
        assertFalse(resp.getResults().get(0).isSuccess());
        assertNotNull(resp.getResults().get(0).getError());
        verify(engine, never()).execute(any(), any(), any());
    }

    @Test
    void missingToolIdIsRejectedNotExecuted() {
        when(authResolver.fromRequest(any())).thenReturn(new AgentAuthContext(null, null, "alice", null));
        ExecuteBindingsRequest req = ExecuteBindingsRequest.builder()
                .bindings(List.of(BindingRequest.builder().bindingId("b1").params(Map.of()).build()))
                .build();

        ExecuteBindingsResponse resp = service.execute(req, null);

        assertEquals(1, resp.getResults().size());
        assertFalse(resp.getResults().get(0).isSuccess());
        verify(engine, never()).execute(any(), any(), any());
    }
}
