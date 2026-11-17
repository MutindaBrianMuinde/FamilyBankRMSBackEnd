package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CanvasGraph;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.Position;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.CompositeToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.CompositeToolDefinitionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link CompositeToolService#validateCompositeReferences} — the save-time guard
 * that rejects reference cycles, over-depth nesting, and references to disabled/unknown composites.
 * Uses a mocked repository so no Spring context / DB is needed.
 */
class CompositeToolReferenceValidationTests {

    private CompositeToolDefinitionRepository repo;
    private CompositeToolService service;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        repo = mock(CompositeToolDefinitionRepository.class);
        ToolRetrievalService retrieval = mock(ToolRetrievalService.class);
        service = new CompositeToolService(repo, mapper, retrieval);
    }

    /** A graph with one composite-reference node pointing at compositeToolId `ref`. */
    private CanvasGraph graphReferencing(String ref) {
        GraphNode start = new GraphNode();
        start.setId("start"); start.setType("start"); start.setPosition(new Position(0, 0));
        GraphNode node = new GraphNode();
        node.setId("n1"); node.setType("http"); node.setPosition(new Position(1, 1));
        node.setHttpMode("reference"); node.setRefKind("composite"); node.setToolRef(ref);
        CanvasGraph g = new CanvasGraph();
        g.setNodes(List.of(start, node));
        g.setEdges(List.of());
        return g;
    }

    private CompositeToolDefinition entity(String id, boolean enabled, CanvasGraph graph) {
        CompositeToolDefinition e = new CompositeToolDefinition();
        e.setCompositeToolId(id);
        e.setEnabled(enabled);
        try {
            e.setGraph(mapper.writeValueAsString(graph));
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
        return e;
    }

    @Test
    void directSelfReference_isRejectedAsCycle() {
        // Tool "A" being saved contains a node that references "A".
        CanvasGraph g = graphReferencing("A");
        when(repo.existsByCompositeToolId("A")).thenReturn(true);
        when(repo.findByCompositeToolId("A")).thenReturn(Optional.of(entity("A", true, g)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.validateCompositeReferences(g, "A"));
        assertTrue(ex.getMessage().toLowerCase().contains("cycle") || ex.getMessage().toLowerCase().contains("itself"),
                "expected a cycle message, got: " + ex.getMessage());
    }

    @Test
    void indirectCycle_AtoBtoA_isRejected() {
        // A -> B, and B -> A. Saving A must be rejected.
        CanvasGraph aGraph = graphReferencing("B");
        CanvasGraph bGraph = graphReferencing("A");
        when(repo.existsByCompositeToolId(anyString())).thenReturn(true);
        when(repo.findByCompositeToolId("B")).thenReturn(Optional.of(entity("B", true, bGraph)));
        when(repo.findByCompositeToolId("A")).thenReturn(Optional.of(entity("A", true, aGraph)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.validateCompositeReferences(aGraph, "A"));
        assertTrue(ex.getMessage().toLowerCase().contains("cycle") || ex.getMessage().toLowerCase().contains("itself"),
                "expected a cycle message, got: " + ex.getMessage());
    }

    @Test
    void referenceToDisabledComposite_isRejected() {
        CanvasGraph g = graphReferencing("B");
        when(repo.existsByCompositeToolId("B")).thenReturn(true);
        when(repo.findByCompositeToolId("B")).thenReturn(Optional.of(entity("B", false, new CanvasGraph())));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.validateCompositeReferences(g, "A"));
        assertTrue(ex.getMessage().toLowerCase().contains("disabled"),
                "expected a disabled message, got: " + ex.getMessage());
    }

    @Test
    void referenceToUnknownComposite_isRejected() {
        CanvasGraph g = graphReferencing("ghost");
        when(repo.existsByCompositeToolId("ghost")).thenReturn(true);
        when(repo.findByCompositeToolId("ghost")).thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.validateCompositeReferences(g, "A"));
        assertTrue(ex.getMessage().toLowerCase().contains("does not exist"),
                "expected a not-found message, got: " + ex.getMessage());
    }

    @Test
    void validAcyclicReference_passes() {
        // A -> B, B references nothing. Saving A is fine.
        CanvasGraph aGraph = graphReferencing("B");
        CanvasGraph bGraph = new CanvasGraph();
        GraphNode bStart = new GraphNode();
        bStart.setId("s"); bStart.setType("start"); bStart.setPosition(new Position(0, 0));
        GraphNode bHttp = new GraphNode();
        bHttp.setId("h"); bHttp.setType("http"); bHttp.setPosition(new Position(1, 1));
        bGraph.setNodes(List.of(bStart, bHttp));
        bGraph.setEdges(List.of());

        when(repo.existsByCompositeToolId("B")).thenReturn(true);
        when(repo.findByCompositeToolId("B")).thenReturn(Optional.of(entity("B", true, bGraph)));

        assertDoesNotThrow(() -> service.validateCompositeReferences(aGraph, "A"));
    }

    @Test
    void deepNesting_beyondMax_isRejected() {
        // Build a straight chain A -> L1 -> L2 -> ... deeper than MAX_COMPOSITE_DEPTH.
        // Each level references the next; all enabled and existing.
        int levels = CompositeToolService.MAX_COMPOSITE_DEPTH + 2;
        when(repo.existsByCompositeToolId(anyString())).thenReturn(true);
        for (int i = 1; i <= levels; i++) {
            String next = (i < levels) ? ("L" + (i + 1)) : null;
            CanvasGraph g = (next != null) ? graphReferencing(next) : new CanvasGraph();
            if (next == null) { g.setNodes(List.of()); g.setEdges(List.of()); }
            when(repo.findByCompositeToolId("L" + i)).thenReturn(Optional.of(entity("L" + i, true, g)));
        }
        CanvasGraph aGraph = graphReferencing("L1");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.validateCompositeReferences(aGraph, "A"));
        assertTrue(ex.getMessage().toLowerCase().contains("deep"),
                "expected a depth message, got: " + ex.getMessage());
    }
}
