package co.ke.emtechhousee.emtr.ai.visualize;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.ToolDefinitionDto;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.CompositeToolService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolDefinitionService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolRetrievalService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolRetrievalService.ToolCandidate;
import co.ke.emtechhousee.emtr.ai.rag.planning.PlanningService;
import co.ke.emtechhousee.emtr.ai.visualize.service.DashboardToolSafety;
import co.ke.emtechhousee.emtr.ai.visualize.service.VisualizeService;
import co.ke.emtechhousee.emtr.ai.visualize.service.VisualizeService.Outcome;
import co.ke.emtechhousee.emtr.ai.visualize.service.VisualizeService.VisualizeResult;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Verifies the VISUALIZE spec generation: intent decomposition → per-intent tool retrieval → Brain spec
 * generation, plus the code-enforced validation that drops bindings referencing non-candidate tools and
 * widgets with dangling data sources.
 */
class VisualizeServiceTests {

    private final ModelResolver modelResolver = mock(ModelResolver.class);
    private final ToolRetrievalService retrieval = mock(ToolRetrievalService.class);
    private final ToolDefinitionService toolDefs = mock(ToolDefinitionService.class);
    private final CompositeToolService composites = mock(CompositeToolService.class);
    private final PlanningService planning = mock(PlanningService.class);
    private final DashboardToolSafety toolSafety = mock(DashboardToolSafety.class);
    private final VisualizeService service =
            new VisualizeService(modelResolver, retrieval, toolDefs, composites, planning, toolSafety);

    /**
     * Build a mocked ChatModel that returns the given texts on successive call(...) invocations. Uses
     * REAL Spring AI response objects (not mocks) so no final-method stubbing is involved.
     */
    private ChatModel chatReturning(String... texts) {
        ChatModel model = mock(ChatModel.class);
        List<ChatResponse> responses = new ArrayList<>();
        for (String t : texts) {
            responses.add(new ChatResponse(List.of(new Generation(new AssistantMessage(t)))));
        }
        var stub = when(model.call(any(Prompt.class)));
        for (ChatResponse r : responses) {
            stub = stub.thenReturn(r);
        }
        return model;
    }

    private ToolCandidate candidate(String toolId) {
        return ToolCandidate.builder().toolId(toolId).toolType("atomic")
                .name(toolId).description("desc").score(0.9).build();
    }

    @Test
    void noCandidateTools_returnsClarify() {
        ChatModel chat = chatReturning("{\"intents\":[\"atm exceptions\"]}");
        when(modelResolver.brainChat()).thenReturn(chat);
        when(retrieval.retrieve(any(), anyInt(), anyDouble())).thenReturn(List.of());

        VisualizeResult result = service.visualize("show me ATM exceptions", List.of());

        assertEquals(Outcome.CLARIFY, result.getOutcome());
    }

    @Test
    void validSpec_isReturned_andInvalidToolBindingDropped() {
        String intents = "{\"intents\":[\"atm exception summary this month\"]}";
        String spec = """
                {
                  "specVersion": "0.9",
                  "title": "ATM Exceptions",
                  "layout": { "type": "grid", "columns": 4 },
                  "dataBindings": [
                    { "id": "a", "toolId": "getDashboardAnalytics", "params": { "moduleId": 1 } },
                    { "id": "b", "toolId": "hallucinatedTool", "params": {} }
                  ],
                  "widgets": [
                    { "id": "w1", "componentType": "kpi-card-row", "title": "Summary",
                      "colspan": 4, "dataSource": "a", "dataMapping": {}, "props": {} },
                    { "id": "w2", "componentType": "donut-chart", "title": "Bad",
                      "colspan": 2, "dataSource": "b", "dataMapping": {}, "props": {} }
                  ]
                }
                """;
        ChatModel chat = chatReturning(intents, spec);
        when(modelResolver.brainChat()).thenReturn(chat);
        when(retrieval.retrieve(any(), anyInt(), anyDouble())).thenReturn(List.of(candidate("getDashboardAnalytics")));
        when(toolSafety.isReadOnly("getDashboardAnalytics")).thenReturn(true);
        when(toolDefs.getByToolId(eq("getDashboardAnalytics")))
                .thenReturn(Optional.of(ToolDefinitionDto.builder()
                        .toolId("getDashboardAnalytics").name("Analytics").build()));

        VisualizeResult result = service.visualize("ATM exceptions this month", List.of());

        assertEquals(Outcome.SPEC, result.getOutcome());
        var out = result.getSpec();
        assertEquals("1.0", out.getSpecVersion(), "specVersion is forced to 1.0");
        assertEquals(1, out.getDataBindings().size(), "binding referencing a non-candidate tool is dropped");
        assertEquals("a", out.getDataBindings().get(0).getId());
        assertEquals(1, out.getWidgets().size(), "widget with a dangling dataSource is dropped");
        assertEquals("w1", out.getWidgets().get(0).getId());
    }
}
