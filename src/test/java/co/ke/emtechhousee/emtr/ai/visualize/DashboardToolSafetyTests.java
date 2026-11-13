package co.ke.emtechhousee.emtr.ai.visualize;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CanvasGraph;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CompositeToolDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.InlineHttpConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToolDefinitionDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition.HttpMethod;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.CompositeToolService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolDefinitionService;
import co.ke.emtechhousee.emtr.ai.visualize.service.DashboardToolSafety;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Verifies the read-only gate that keeps mutation tools out of dashboards — the fix for a live incident
 * where a "show me active vs inactive users" request bound a widget to {@code create_subsidiary} and
 * rendering the dashboard POSTed a real subsidiary.
 */
class DashboardToolSafetyTests {

    private final ToolDefinitionService atomicTools = mock(ToolDefinitionService.class);
    private final CompositeToolService composites = mock(CompositeToolService.class);
    private final DashboardToolSafety safety = new DashboardToolSafety(atomicTools, composites);

    private ToolDefinitionDto atomic(String toolId, HttpMethod method) {
        return ToolDefinitionDto.builder().toolId(toolId).httpMethod(method).build();
    }

    private GraphNode inlineHttp(String id, HttpMethod method) {
        return GraphNode.builder().id(id).type("http").httpMode("inline")
                .http(InlineHttpConfig.builder().httpMethod(method).endpoint("/x").build())
                .build();
    }

    private CompositeToolDto composite(String id, GraphNode... nodes) {
        CanvasGraph g = new CanvasGraph();
        g.setNodes(List.of(nodes));
        g.setEdges(List.of());
        return CompositeToolDto.builder().compositeToolId(id).graph(g).build();
    }

    @Test
    void atomicGetIsReadOnly() {
        when(atomicTools.getByToolId("getAnalytics")).thenReturn(Optional.of(atomic("getAnalytics", HttpMethod.GET)));
        assertTrue(safety.isReadOnly("getAnalytics"));
    }

    @Test
    void atomicPostIsNotReadOnly() {
        when(atomicTools.getByToolId("create_subsidiary"))
                .thenReturn(Optional.of(atomic("create_subsidiary", HttpMethod.POST)));
        assertFalse(safety.isReadOnly("create_subsidiary"));
    }

    @Test
    void compositeWithAnyWriteNodeIsNotReadOnly() {
        when(atomicTools.getByToolId("create_subsidiary")).thenReturn(Optional.empty());
        when(composites.getByCompositeToolId("create_subsidiary")).thenReturn(Optional.of(
                composite("create_subsidiary", inlineHttp("n1", HttpMethod.POST))));
        assertFalse(safety.isReadOnly("create_subsidiary"));
    }

    @Test
    void compositeWithOnlyGetNodesIsReadOnly() {
        when(atomicTools.getByToolId("reportBundle")).thenReturn(Optional.empty());
        when(composites.getByCompositeToolId("reportBundle")).thenReturn(Optional.of(
                composite("reportBundle", inlineHttp("n1", HttpMethod.GET), inlineHttp("n2", HttpMethod.GET))));
        assertTrue(safety.isReadOnly("reportBundle"));
    }

    @Test
    void unknownToolIsNotReadOnly() {
        when(atomicTools.getByToolId("ghost")).thenReturn(Optional.empty());
        when(composites.getByCompositeToolId("ghost")).thenReturn(Optional.empty());
        assertFalse(safety.isReadOnly("ghost"));
        assertFalse(safety.isReadOnly(null));
        assertFalse(safety.isReadOnly("  "));
    }
}
