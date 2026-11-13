package co.ke.emtechhousee.emtr.ai.rag.execution;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.InlineHttpConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestBody;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.SchemaField;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link ToolExecutionEngine#pauseDecision} — the auto-proceed-vs-pause gate.
 * Uses an inline HTTP node so no Spring beans / DB are needed (pauseDecision only reads node.http
 * for inline nodes).
 */
class ToolExecutionPauseDecisionTests {

    /** Engine with null collaborators — pauseDecision on an INLINE node never touches them. */
    private final ToolExecutionEngine engine =
            new ToolExecutionEngine(null, null, null, null, null, null);

    private GraphNode inlineHttpNodeWithBody(SchemaField... fields) {
        GraphNode n = new GraphNode();
        n.setId("http1");
        n.setType("http");
        n.setLabel("Create X");
        n.setHttpMode("inline");
        InlineHttpConfig http = new InlineHttpConfig();
        http.setHttpMethod(ToolDefinition.HttpMethod.POST);
        http.setEndpoint("/api/v1/x");
        RequestBody body = new RequestBody();
        body.setContentType("application/json");
        body.setFields(List.of(fields));
        http.setRequestBody(body);
        n.setHttp(http);
        return n;
    }

    private SchemaField field(String name, boolean required, String def) {
        SchemaField f = new SchemaField();
        f.setName(name); f.setType("string"); f.setRequired(required); f.setDefaultValue(def);
        return f;
    }

    @Test
    void allRequiredPresentDeterministically_autoProceeds() {
        GraphNode node = inlineHttpNodeWithBody(field("name", true, null), field("code", true, null));
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("name", "US Dollar");
        inputs.put("code", "USD");
        var pending = engine.pauseDecision(node, "create_currency", inputs, new HashSet<>(), new LinkedHashMap<>(), 1);
        assertNull(pending, "all required params present deterministically → should auto-proceed (null)");
    }

    @Test
    void inferredParam_pauses() {
        GraphNode node = inlineHttpNodeWithBody(field("name", true, null), field("code", true, null));
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("name", "US Dollar");
        inputs.put("code", "USD");
        Set<String> inferred = new HashSet<>(Set.of("code")); // resolver inferred `code`
        var pending = engine.pauseDecision(node, "create_currency", inputs, inferred, new LinkedHashMap<>(), 1);
        assertNotNull(pending, "an inferred param must pause");
        assertTrue(pending.getInferredParams().contains("code"));
        assertEquals("http1", pending.getPendingNodeId());
        assertTrue(pending.getProposedInputs().containsKey("code"));
    }

    @Test
    void missingRequiredParam_pauses() {
        GraphNode node = inlineHttpNodeWithBody(field("name", true, null), field("code", true, null));
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("name", "US Dollar"); // `code` missing
        var pending = engine.pauseDecision(node, "create_currency", inputs, new HashSet<>(), new LinkedHashMap<>(), 1);
        assertNotNull(pending, "a missing required param must pause");
        assertTrue(pending.getMissingParams().contains("code"));
    }

    @Test
    void missingButHasDefault_autoProceeds() {
        GraphNode node = inlineHttpNodeWithBody(field("name", true, null), field("status", true, "true"));
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("name", "US Dollar"); // status absent but has a default
        var pending = engine.pauseDecision(node, "create_currency", inputs, new HashSet<>(), new LinkedHashMap<>(), 1);
        assertNull(pending, "a required param with a declared default is deterministic → auto-proceed");
    }

    @Test
    void optionalMissingParam_autoProceeds() {
        GraphNode node = inlineHttpNodeWithBody(field("name", true, null), field("note", false, null));
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("name", "US Dollar"); // optional `note` absent
        var pending = engine.pauseDecision(node, "create_currency", inputs, new HashSet<>(), new LinkedHashMap<>(), 1);
        assertNull(pending, "an optional missing param does not force a pause");
    }
}
