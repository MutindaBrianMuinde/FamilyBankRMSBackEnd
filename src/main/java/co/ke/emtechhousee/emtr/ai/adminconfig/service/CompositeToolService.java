package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.CompositeToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.CompositeToolDefinitionRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Service for managing Composite (canvas-authored) Tool Definitions (Phase 3/4).
 *
 * <p>Persists the full canvas graph under a single name. Validates that the first non-start node
 * is an LLM Resolver node or an HTTP node, per the canvas contract.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class CompositeToolService {

    private final CompositeToolDefinitionRepository repository;
    private final ObjectMapper objectMapper;
    private final ToolRetrievalService toolRetrievalService;

    // ══════════════════════════════════════════════════════════════════════════
    // CRUD
    // ══════════════════════════════════════════════════════════════════════════

    @Transactional
    public CompositeToolDto create(CompositeToolRequest request, String createdBy) {
        String compositeToolId = resolveCompositeToolId(request);
        validateGraph(request.getGraph());
        validateCompositeReferences(request.getGraph(), compositeToolId);

        if (repository.existsByCompositeToolId(compositeToolId)) {
            throw new IllegalArgumentException("A tool with ID '" + compositeToolId + "' already exists");
        }

        CompositeToolDefinition entity = CompositeToolDefinition.builder()
                .compositeToolId(compositeToolId)
                .name(request.getName())
                .description(request.getDescription())
                .category(request.getCategory())
                .tags(request.getTags())
                .graph(toJson(request.getGraph()))
                .enabled(request.getEnabled() != null ? request.getEnabled() : true)
                .createdBy(createdBy)
                .build();

        CompositeToolDefinition saved = repository.save(entity);
        log.info("Created composite tool: id={}, compositeToolId={}", saved.getId(), saved.getCompositeToolId());
        warnIfBlankDescription(saved);
        toolRetrievalService.indexCompositeToolAfterCommit(saved);
        return toDto(saved);
    }

    @Transactional
    public CompositeToolDto update(UUID id, CompositeToolRequest request) {
        CompositeToolDefinition entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Composite tool not found: " + id));

        validateGraph(request.getGraph());

        // Capture pre-update state to decide whether the retrieval index needs touching. We only
        // re-embed when the text that gets embedded (name + description) actually changed, when the
        // enabled flag flipped, or on a rename — a plain canvas edit (moving nodes, editing steps)
        // must NOT trigger a costly re-embedding.
        String previousCompositeToolId = entity.getCompositeToolId();
        String previousName = entity.getName();
        String previousDescription = entity.getDescription();
        boolean previousEnabled = entity.isEnabled();

        String compositeToolId = resolveCompositeToolId(request);
        if (!entity.getCompositeToolId().equals(compositeToolId)) {
            if (repository.existsByCompositeToolId(compositeToolId)) {
                throw new IllegalArgumentException("A tool with ID '" + compositeToolId + "' already exists");
            }
            entity.setCompositeToolId(compositeToolId);
        }

        // Reject reference cycles / over-depth chains / disabled references, using both the current
        // and (if renaming) the new id as the "self" identity so a rename can't sneak in a cycle.
        validateCompositeReferences(request.getGraph(), compositeToolId);
        validateCompositeReferences(request.getGraph(), previousCompositeToolId);

        entity.setName(request.getName());
        entity.setDescription(request.getDescription());
        entity.setCategory(request.getCategory());
        entity.setTags(request.getTags());
        entity.setGraph(toJson(request.getGraph()));
        if (request.getEnabled() != null) {
            entity.setEnabled(request.getEnabled());
        }

        CompositeToolDefinition saved = repository.save(entity);
        log.info("Updated composite tool: id={}, compositeToolId={}", saved.getId(), saved.getCompositeToolId());

        boolean renamed = !previousCompositeToolId.equals(saved.getCompositeToolId());
        boolean embeddedTextChanged = !java.util.Objects.equals(previousName, saved.getName())
                || !java.util.Objects.equals(previousDescription, saved.getDescription());
        boolean enabledChanged = previousEnabled != saved.isEnabled();

        if (renamed || embeddedTextChanged || enabledChanged) {
            // On rename, drop the vector under the old id before (re)indexing under the new one.
            if (renamed) {
                toolRetrievalService.removeToolAfterCommit(previousCompositeToolId);
            }
            // Re-embed only when the embedded text/enabled-state actually changed (or on rename,
            // to move the vector to the new id).
            warnIfBlankDescription(saved);
            toolRetrievalService.indexCompositeToolAfterCommit(saved);
            log.debug("Tool '{}' retrieval index updated (renamed={}, textChanged={}, enabledChanged={})",
                    saved.getCompositeToolId(), renamed, embeddedTextChanged, enabledChanged);
        } else {
            log.debug("Tool '{}' updated with no change to embedded text — skipping re-embedding",
                    saved.getCompositeToolId());
        }
        return toDto(saved);
    }

    public Optional<CompositeToolDto> getById(UUID id) {
        return repository.findById(id).map(this::toDto);
    }

    public Optional<CompositeToolDto> getByCompositeToolId(String compositeToolId) {
        return repository.findByCompositeToolId(compositeToolId).map(this::toDto);
    }

    @Transactional
    public void delete(UUID id) {
        CompositeToolDefinition entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Composite tool not found: " + id));
        String compositeToolId = entity.getCompositeToolId();
        repository.deleteById(id);
        toolRetrievalService.removeToolAfterCommit(compositeToolId);
        log.info("Deleted composite tool: id={}, compositeToolId={}", id, compositeToolId);
    }

    public CompositeToolListResponse listAll(String category, String search) {
        List<CompositeToolDefinition> tools;
        if (search != null && !search.isBlank()) {
            tools = repository.searchByNameOrDescription(search.trim());
        } else if (category != null && !category.isBlank()) {
            tools = repository.findByCategory(category);
        } else {
            tools = repository.findAll();
        }

        List<CompositeToolSummary> summaries = tools.stream().map(this::toSummary).toList();
        List<String> categories = repository.findDistinctCategories();

        return CompositeToolListResponse.builder()
                .tools(summaries)
                .totalCount(summaries.size())
                .categories(categories)
                .build();
    }

    @Transactional
    public CompositeToolDto toggleEnabled(UUID id, boolean enabled) {
        CompositeToolDefinition entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Composite tool not found: " + id));
        entity.setEnabled(enabled);
        CompositeToolDefinition saved = repository.save(entity);
        // Enabling (re)indexes it; disabling removes it from the retrieval index.
        toolRetrievalService.indexCompositeToolAfterCommit(saved);
        return toDto(saved);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Validation
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Enforces the canvas contract: a graph must exist, have at least one non-start node, and the
     * first node reached from start must be an LLM Resolver node or an HTTP node.
     *
     * <p>Public so the agent execution engine (Phase 6) can validate a stored graph before walking it.
     */
    public void validateGraph(CanvasGraph graph) {
        if (graph == null || graph.getNodes() == null || graph.getNodes().isEmpty()) {
            throw new IllegalArgumentException("Canvas graph is empty — add at least one node before saving");
        }

        GraphNode first = firstOperationalNode(graph);
        if (first == null) {
            throw new IllegalArgumentException("Canvas must have a first node (LLM Resolver or HTTP) after Start");
        }
        String type = first.getType() == null ? "" : first.getType().toLowerCase(Locale.ROOT);
        if (!type.equals("llm") && !type.equals("http")) {
            throw new IllegalArgumentException("The first node must be an LLM Resolver node or an HTTP node");
        }
        if (type.equals("http")) {
            boolean hasInline = first.getHttp() != null && first.getHttp().getEndpoint() != null
                    && !first.getHttp().getEndpoint().isBlank();
            boolean hasRef = first.getToolRef() != null && !first.getToolRef().isBlank();
            if (!hasInline && !hasRef) {
                throw new IllegalArgumentException("The first HTTP node must define an endpoint or reference an existing tool");
            }
        }
    }

    /**
     * Resolve the first operational node: the target of the edge leaving the start node, or the
     * first non-start node if no explicit start edge exists.
     *
     * <p>Public so the agent execution engine (Phase 6) can walk a stored graph.
     */
    public GraphNode firstOperationalNode(CanvasGraph graph) {
        GraphNode start = graph.getNodes().stream()
                .filter(n -> "start".equalsIgnoreCase(n.getType()))
                .findFirst().orElse(null);

        if (start != null && graph.getEdges() != null) {
            Optional<GraphEdge> fromStart = graph.getEdges().stream()
                    .filter(e -> start.getId().equals(e.getSourceNodeId()))
                    .findFirst();
            if (fromStart.isPresent()) {
                String targetId = fromStart.get().getTargetNodeId();
                return graph.getNodes().stream()
                        .filter(n -> n.getId().equals(targetId))
                        .findFirst().orElse(null);
            }
        }

        return graph.getNodes().stream()
                .filter(n -> !"start".equalsIgnoreCase(n.getType()) && !"end".equalsIgnoreCase(n.getType()))
                .findFirst().orElse(null);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Composite-reference validation (Phase 2: nested composite tools)
    // ══════════════════════════════════════════════════════════════════════════

    /** Max nesting depth for referenced composite tools (runtime + save-time guard). */
    public static final int MAX_COMPOSITE_DEPTH = 5;

    /** True when a graph node references another composite tool (vs an atomic tool or inline HTTP). */
    public boolean isCompositeReference(GraphNode node) {
        if (node == null) return false;
        boolean isReference = "reference".equalsIgnoreCase(node.getHttpMode())
                || (node.getToolRef() != null && !node.getToolRef().isBlank() && node.getHttp() == null);
        if (!isReference || node.getToolRef() == null || node.getToolRef().isBlank()) return false;
        if ("composite".equalsIgnoreCase(node.getRefKind())) return true;
        // refKind may be absent on older graphs — fall back to registry membership.
        if ("atomic".equalsIgnoreCase(node.getRefKind())) return false;
        return repository.existsByCompositeToolId(node.getToolRef());
    }

    /**
     * Validate that a graph's composite references form no cycle and don't exceed the max nesting
     * depth, treating {@code selfCompositeToolId} as the tool being saved (which does not yet exist,
     * or is being updated). Throws {@link IllegalArgumentException} with a clear message on any
     * cycle, over-depth chain, or reference to a disabled/unknown composite.
     */
    public void validateCompositeReferences(CanvasGraph graph, String selfCompositeToolId) {
        if (graph == null || graph.getNodes() == null) return;
        Deque<String> stack = new ArrayDeque<>();
        if (selfCompositeToolId != null && !selfCompositeToolId.isBlank()) {
            stack.push(selfCompositeToolId);
        }
        validateGraphReferencesRec(graph, stack, 1);
    }

    private void validateGraphReferencesRec(CanvasGraph graph, Deque<String> stack, int depth) {
        if (graph.getNodes() == null) return;
        for (GraphNode node : graph.getNodes()) {
            if (!isCompositeReference(node)) continue;
            String ref = node.getToolRef().trim();

            if (stack.contains(ref)) {
                throw new IllegalArgumentException(
                        "This tool would reference itself (cycle detected via composite tool '" + ref
                        + "'). A tool cannot include itself, directly or indirectly.");
            }
            if (depth >= MAX_COMPOSITE_DEPTH) {
                throw new IllegalArgumentException(
                        "Composite tools are nested too deeply (max " + MAX_COMPOSITE_DEPTH
                        + "). Flatten the chain around '" + ref + "'.");
            }

            CompositeToolDefinition child = repository.findByCompositeToolId(ref).orElse(null);
            if (child == null) {
                throw new IllegalArgumentException(
                        "Referenced composite tool '" + ref + "' does not exist.");
            }
            if (!child.isEnabled()) {
                throw new IllegalArgumentException(
                        "Referenced composite tool '" + ref + "' is disabled. Enable it, or remove the reference.");
            }

            CanvasGraph childGraph = parseGraph(child.getGraph());
            if (childGraph != null) {
                stack.push(ref);
                validateGraphReferencesRec(childGraph, stack, depth + 1);
                stack.pop();
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * A tool with a blank description is persisted but can never be retrieved by the planner
     * (description is the sole relevance signal for embedding-based recall). Surface this loudly
     * at save time so admins know the tool will be invisible to the agent.
     */
    private void warnIfBlankDescription(CompositeToolDefinition tool) {
        if (tool.isEnabled() && (tool.getDescription() == null || tool.getDescription().isBlank())) {
            log.warn("Composite tool '{}' saved with a blank description — it will NOT be discoverable by the planner "
                    + "until a description is added.", tool.getCompositeToolId());
        }
    }

    private String resolveCompositeToolId(CompositeToolRequest request) {
        if (request.getCompositeToolId() != null && !request.getCompositeToolId().isBlank()) {
            return request.getCompositeToolId().trim();
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("A name is required to save the tool");
        }
        String slug = request.getName().trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (slug.isBlank()) {
            slug = "tool_" + System.currentTimeMillis();
        }
        return slug;
    }

    private CompositeToolDto toDto(CompositeToolDefinition entity) {
        return CompositeToolDto.builder()
                .id(entity.getId())
                .compositeToolId(entity.getCompositeToolId())
                .name(entity.getName())
                .description(entity.getDescription())
                .category(entity.getCategory())
                .tags(entity.getTags())
                .graph(parseGraph(entity.getGraph()))
                .enabled(entity.isEnabled())
                .createdBy(entity.getCreatedBy())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private CompositeToolSummary toSummary(CompositeToolDefinition entity) {
        CanvasGraph graph = parseGraph(entity.getGraph());
        int nodeCount = graph != null && graph.getNodes() != null ? graph.getNodes().size() : 0;
        return CompositeToolSummary.builder()
                .id(entity.getId())
                .compositeToolId(entity.getCompositeToolId())
                .name(entity.getName())
                .description(entity.getDescription())
                .category(entity.getCategory())
                .nodeCount(nodeCount)
                .enabled(entity.isEnabled())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private CanvasGraph parseGraph(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, CanvasGraph.class);
        } catch (JsonProcessingException e) {
            log.error("Failed to parse composite tool graph: {}", e.getMessage());
            return null;
        }
    }

    private String toJson(Object obj) {
        if (obj == null) return null;
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize composite tool graph: {}", e.getMessage());
            throw new RuntimeException("JSON serialization failed", e);
        }
    }
}
