package co.ke.emtechhousee.emtr.ai.visualize;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CanvasGraph;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.InlineHttpConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.NodeSampleResponse;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies that captured sample responses survive the graph JSON round-trip the backend performs on
 * save/reload ({@code toJson(graph)} → DB → {@code readValue(json, CanvasGraph.class)}). Before adding
 * {@code sampleResponses} to the backend {@code InlineHttpConfig} DTO, Jackson silently dropped them,
 * so samples captured on the frontend never reached the DB.
 */
class CompositeToolSamplePersistenceTests {

    // Same lenient config the composite tool service uses.
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Test
    void sampleResponsesSurviveGraphRoundTrip() throws Exception {
        NodeSampleResponse success = NodeSampleResponse.builder()
                .category("success").httpStatus(200).label("Normal response")
                .body("{\"result\":{\"summary\":{\"matched\":{\"count\":42}}}}")
                .capturedAt("2026-11-12T10:00:00Z").capturedBy("run")
                .build();
        NodeSampleResponse failure = NodeSampleResponse.builder()
                .category("failure").httpStatus(404).label("Not found")
                .body("{\"message\":\"no data\"}").capturedAt("2026-11-12T10:01:00Z").capturedBy("manual")
                .build();

        InlineHttpConfig http = InlineHttpConfig.builder()
                .endpoint("/api/v1/analytics")
                .sampleResponses(List.of(success, failure))
                .build();
        GraphNode node = GraphNode.builder().id("n1").type("http").httpMode("inline").http(http).build();
        CanvasGraph graph = new CanvasGraph();
        graph.setNodes(List.of(node));
        graph.setEdges(List.of());

        // Serialize (save) → deserialize (reload), exactly as the service does.
        String json = mapper.writeValueAsString(graph);
        assertTrue(json.contains("sampleResponses"), "sampleResponses must be serialized into the graph JSON");

        CanvasGraph restored = mapper.readValue(json, CanvasGraph.class);
        List<NodeSampleResponse> samples = restored.getNodes().get(0).getHttp().getSampleResponses();

        assertNotNull(samples, "samples must survive reload");
        assertEquals(2, samples.size());
        assertEquals("success", samples.get(0).getCategory());
        assertEquals(200, samples.get(0).getHttpStatus());
        assertTrue(samples.get(0).getBody().contains("matched"));
        assertEquals("failure", samples.get(1).getCategory());
        assertEquals("manual", samples.get(1).getCapturedBy());
    }
}
