package co.ke.emtechhousee.emtr.ai.visualize.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CanvasGraph;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.InlineHttpConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.CompositeToolService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolDefinitionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Safety gate for dashboard data bindings: a dashboard renders by executing its bound tools on every
 * view/refresh, so only <b>read-only</b> tools may back a widget — a dashboard must never cause writes.
 *
 * <p>A tool is read-only when every HTTP it performs is a {@code GET}:
 * <ul>
 *   <li>Atomic tool → its {@code httpMethod} is GET.</li>
 *   <li>Composite tool → every HTTP node is GET, whether inline or a reference to an atomic/composite
 *       tool (walked recursively, with cycle + depth guards).</li>
 * </ul>
 * Anything unknown or non-GET is treated as unsafe. Used both when selecting candidate tools for a
 * {@code DashboardSpec} and (defensively) before executing a binding.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class DashboardToolSafety {

    private final ToolDefinitionService toolDefinitionService;
    private final CompositeToolService compositeToolService;

    /** True only if the tool (atomic or composite) performs reads exclusively. */
    public boolean isReadOnly(String toolId) {
        if (toolId == null || toolId.isBlank()) return false;
        var atomic = toolDefinitionService.getByToolId(toolId);
        if (atomic.isPresent()) {
            return isGet(atomic.get().getHttpMethod());
        }
        var composite = compositeToolService.getByCompositeToolId(toolId);
        if (composite.isPresent()) {
            return graphReadOnly(composite.get().getGraph(), new HashSet<>(Set.of(toolId)), 1);
        }
        // Unknown tool id — never assume it is safe.
        log.warn("Dashboard tool '{}' not found in the registry — treating as NOT read-only", toolId);
        return false;
    }

    private boolean graphReadOnly(CanvasGraph graph, Set<String> visited, int depth) {
        if (graph == null || graph.getNodes() == null) return false;
        if (depth > CompositeToolService.MAX_COMPOSITE_DEPTH) return false;
        for (GraphNode node : graph.getNodes()) {
            if (node == null) continue;
            String type = node.getType() == null ? "" : node.getType().toLowerCase(Locale.ROOT);
            if (!"http".equals(type)) continue; // start/end/llm perform no HTTP

            InlineHttpConfig http = node.getHttp();
            if (http != null) {
                if (!isGet(http.getHttpMethod())) return false;
            } else if (node.getToolRef() != null && !node.getToolRef().isBlank()) {
                String ref = node.getToolRef().trim();
                var refAtomic = toolDefinitionService.getByToolId(ref);
                if (refAtomic.isPresent()) {
                    if (!isGet(refAtomic.get().getHttpMethod())) return false;
                } else {
                    if (!visited.add(ref)) continue; // already walked — cycle guard
                    var refComposite = compositeToolService.getByCompositeToolId(ref);
                    if (refComposite.isEmpty()) return false; // dangling reference — unsafe
                    if (!graphReadOnly(refComposite.get().getGraph(), visited, depth + 1)) return false;
                }
            } else {
                return false; // http node with no resolvable config — unknown, treat as unsafe
            }
        }
        return true;
    }

    private boolean isGet(ToolDefinition.HttpMethod method) {
        return method == ToolDefinition.HttpMethod.GET;
    }
}
