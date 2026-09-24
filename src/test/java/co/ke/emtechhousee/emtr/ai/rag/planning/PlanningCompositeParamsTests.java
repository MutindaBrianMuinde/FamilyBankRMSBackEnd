package co.ke.emtechhousee.emtr.ai.rag.planning;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CanvasGraph;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CompositeToolDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.InlineHttpConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.Position;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestBody;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.SchemaField;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.CompositeToolService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolDefinitionService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Verifies that for a composite-of-composites (tool_a → tool_b), the planner is shown ONLY the
 * first non-executed tool's parameters — and that it recurses through composite references to
 * resolve the actual inline contract (fixes the "(none / unknown)" bug).
 */
class PlanningCompositeParamsTests {

    private GraphNode start() {
        GraphNode n = new GraphNode();
        n.setId("start"); n.setType("start"); n.setPosition(new Position(0, 0));
        return n;
    }

    private GraphNode compositeRef(String id, String toolRef) {
        GraphNode n = new GraphNode();
        n.setId(id); n.setType("http"); n.setPosition(new Position(1, 1));
        n.setHttpMode("reference"); n.setRefKind("composite"); n.setToolRef(toolRef);
        return n;
    }

    private SchemaField field(String name, String type, boolean required, String def) {
        SchemaField f = new SchemaField();
        f.setName(name); f.setType(type); f.setRequired(required); f.setDefaultValue(def);
        return f;
    }

    @Test
    void compositeOfComposites_surfacesOnlyFirstToolParams_recursingIntoRef() {
        ToolDefinitionService atomic = mock(ToolDefinitionService.class);
        CompositeToolService composites = mock(CompositeToolService.class);
        PlanningService planning = new PlanningService(null, null, atomic, composites);

        // Parent graph: start → create_subsidiary(ref) → create_currency(ref)
        GraphNode subRef = compositeRef("n-sub", "create_subsidiary");
        GraphNode curRef = compositeRef("n-cur", "create_currency");
        CanvasGraph parent = new CanvasGraph();
        parent.setNodes(List.of(start(), subRef, curRef));
        parent.setEdges(List.of());
        CompositeToolDto parentDto = CompositeToolDto.builder()
                .compositeToolId("create_subsidiary_with_its_currencies").graph(parent).build();

        // create_subsidiary graph: start → inline HTTP with the 4 subsidiary fields
        GraphNode subHttp = new GraphNode();
        subHttp.setId("sub-http"); subHttp.setType("http"); subHttp.setHttpMode("inline");
        subHttp.setPosition(new Position(1, 1));
        InlineHttpConfig http = new InlineHttpConfig();
        http.setHttpMethod(ToolDefinition.HttpMethod.POST);
        http.setEndpoint("/api/v1/subsidiary-config/create");
        RequestBody body = new RequestBody();
        body.setContentType("application/json");
        body.setFields(List.of(
                field("subsidiaryName", "string", true, null),
                field("subsidiaryCode", "string", true, null),
                field("shortName", "string", true, null),
                field("status", "boolean", true, "true")));
        http.setRequestBody(body);
        subHttp.setHttp(http);
        CanvasGraph subGraph = new CanvasGraph();
        subGraph.setNodes(List.of(start(), subHttp));
        subGraph.setEdges(List.of());
        CompositeToolDto subDto = CompositeToolDto.builder()
                .compositeToolId("create_subsidiary").graph(subGraph).build();

        // Mock behaviour: firstOperationalNode returns the first non-start node of each graph.
        when(composites.firstOperationalNode(parent)).thenReturn(subRef);
        when(composites.firstOperationalNode(subGraph)).thenReturn(subHttp);
        when(composites.isCompositeReference(subRef)).thenReturn(true);
        when(composites.isCompositeReference(subHttp)).thenReturn(false);
        when(composites.getByCompositeToolId("create_subsidiary")).thenReturn(Optional.of(subDto));

        String params = planning.renderCompositeParams(parentDto);

        // Must contain the SUBSIDIARY params (first tool), resolved by recursing into the ref.
        assertTrue(params.contains("subsidiaryName"), "should list subsidiaryName; got:\n" + params);
        assertTrue(params.contains("subsidiaryCode"), "should list subsidiaryCode; got:\n" + params);
        assertTrue(params.contains("shortName"), "should list shortName; got:\n" + params);
        assertTrue(params.contains("status"), "should list status; got:\n" + params);
        assertTrue(params.contains("default: true"), "status default should surface; got:\n" + params);
        // Must NOT leak the SECOND tool's currency params.
        assertFalse(params.contains("currencyName"), "must not include second tool's params; got:\n" + params);
        assertFalse(params.contains("currencyCode"), "must not include second tool's params; got:\n" + params);
        // And it must not be empty (the old bug produced nothing for composite-of-composites).
        assertFalse(params.isBlank(), "params must not be blank for a composite-of-composites");
    }
}
