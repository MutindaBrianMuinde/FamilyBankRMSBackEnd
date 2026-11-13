package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.CompositeToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.CompositeToolDefinitionRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.ToolDefinitionRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.VectorStoreResolver;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Phase 4/5 — Tool retrieval index.
 *
 * <p>Maintains a <b>separate</b> pgvector index (distinct from the FAQ/RAG knowledge-base index),
 * holding one vector per <i>enabled</i> tool — both atomic {@link ToolDefinition}s and
 * canvas-authored {@link CompositeToolDefinition}s. The embedded text is the tool's
 * natural-language {@code description} (plus its name), which is what the planner's similarity
 * search compares the user's request against.
 *
 * <h3>Dimension / model-swap safety (P0)</h3>
 * The index table is <b>dimension-suffixed</b> ({@code ai_tool_index_<dim>}), mirroring the RAG
 * path's "one table per embedding dimension" approach. This guarantees vectors produced by
 * different-dimension models never mix in the same table. When the default embedding model
 * changes (dimension and/or model), {@link #reindexAll()} rebuilds into the correct table and the
 * stale table for the previous signature is dropped. All index reads/writes resolve the table for
 * the <i>current</i> default embedding model, so index-time and query-time always agree.
 *
 * <h3>Transactional safety (P1)</h3>
 * Mutations from {@code CompositeToolService}/{@code ToolDefinitionService} run inside a JPA
 * transaction. Vector writes are deferred to <b>after commit</b> via
 * {@link TransactionSynchronizationManager} so a rolled-back save never leaves an orphaned vector.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ToolRetrievalService {

    /** Base name for the dimension-suffixed tool index tables (e.g. {@code ai_tool_index_1536}). */
    static final String TOOL_INDEX_BASE = "ai_tool_index";

    private static final int DEFAULT_TOP_K = 5;
    private static final double SIMILARITY_THRESHOLD = 0.3;

    private final ModelResolver modelResolver;
    private final VectorStoreResolver vectorStoreResolver;
    private final CompositeToolDefinitionRepository compositeRepo;
    private final ToolDefinitionRepository atomicRepo;
    private final JdbcTemplate jdbcTemplate;

    /** Last-known index signature "modelName|dim" the index was (re)built against. */
    private final AtomicReference<String> currentSignature = new AtomicReference<>(null);

    /** Simple health record so a saved-but-unindexed tool is observable, not silent. */
    @Data
    @Builder
    public static class IndexHealth {
        private boolean embeddingConfigured;
        private String activeTable;
        private String signature;
        private long indexedCount;
        private String lastError;
        private LocalDateTime lastErrorAt;
        private LocalDateTime lastReindexAt;
    }

    private volatile String lastError;
    private volatile LocalDateTime lastErrorAt;
    private volatile LocalDateTime lastReindexAt;

    // ══════════════════════════════════════════════════════════════════════════
    // Public result shape
    // ══════════════════════════════════════════════════════════════════════════

    @Data
    @Builder
    public static class ToolCandidate {
        private String toolId;
        private String toolType;   // "atomic" | "composite"
        private String name;
        private String description;
        private double score;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Index maintenance — called by the tool services (deferred to after-commit)
    // ══════════════════════════════════════════════════════════════════════════

    /** After-commit upsert of a composite tool. Safe to call inside a @Transactional method. */
    public void indexCompositeToolAfterCommit(CompositeToolDefinition tool) {
        if (tool == null) return;
        String id = tool.getCompositeToolId();
        String text = embeddingText(tool.getName(), tool.getDescription());
        boolean enabled = tool.isEnabled();
        boolean hasDescription = tool.getDescription() != null && !tool.getDescription().isBlank();
        runAfterCommit(() -> upsert("composite", id, tool.getName(), text, enabled, hasDescription));
    }

    /** After-commit upsert of an atomic tool. */
    public void indexAtomicToolAfterCommit(ToolDefinition tool) {
        if (tool == null) return;
        String id = tool.getToolId();
        String text = embeddingText(tool.getName(), tool.getDescription());
        boolean enabled = tool.isEnabled();
        boolean hasDescription = tool.getDescription() != null && !tool.getDescription().isBlank();
        runAfterCommit(() -> upsert("atomic", id, tool.getName(), text, enabled, hasDescription));
    }

    /** After-commit removal of a tool from the index by id (composite id or atomic toolId). */
    public void removeToolAfterCommit(String toolId) {
        if (toolId == null || toolId.isBlank()) return;
        runAfterCommit(() -> removeTool(toolId));
    }

    /**
     * Upsert one tool vector: always remove any stale vector first (clean rename/update), then add
     * only if the tool is enabled and has a non-blank description. Failures are recorded to health
     * and swallowed so tool CRUD is never blocked by an indexing problem.
     */
    private void upsert(String toolType, String toolId, String name, String text,
                        boolean enabled, boolean hasDescription) {
        try {
            removeTool(toolId);
            if (!enabled) {
                log.debug("Tool '{}' disabled — left out of retrieval index", toolId);
                return;
            }
            if (!hasDescription) {
                log.warn("Tool '{}' has a blank description — it will NOT be retrievable by the planner", toolId);
                return;
            }
            VectorStore store = toolIndexStore();
            if (store == null) {
                recordError("No default embedding model configured — tool '" + toolId + "' not indexed");
                return;
            }
            store.add(List.of(toDoc(toolType, toolId, name, text)));
            log.info("Indexed {} tool '{}' into {}", toolType, toolId, activeTableName());
        } catch (Exception e) {
            recordError("Failed to index tool '" + toolId + "': " + e.getMessage());
            log.error("Failed to index tool '{}': {}", toolId, e.getMessage(), e);
        }
    }

    /** Remove a tool vector by metadata filter. Injection-safe (single quotes escaped). */
    public void removeTool(String toolId) {
        if (toolId == null || toolId.isBlank()) return;
        try {
            VectorStore store = toolIndexStore();
            if (store == null) return;
            store.delete("tool_id == '" + toolId.replace("'", "''") + "'");
            log.debug("Removed tool '{}' from {}", toolId, activeTableName());
        } catch (Exception e) {
            log.warn("Could not remove tool '{}' from index: {}", toolId, e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Full rebuild (also the model/dimension-swap migration path)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Rebuild the entire tool index from scratch for the CURRENT default embedding model, batching
     * all embeddings into a single {@code add} call, and dropping any stale index table left over
     * from a previous embedding model/dimension. Returns the number of tools indexed.
     */
    public synchronized int reindexAll() {
        Optional<AiModelConfig> defOpt = modelResolver.defaultEmbeddingConfig();
        if (defOpt.isEmpty() || defOpt.get().getDimension() == null) {
            throw new IllegalStateException(
                    "No default embedding model (with a dimension) configured. Set one under Models → Embedding before indexing tools.");
        }
        AiModelConfig def = defOpt.get();
        int dim = def.getDimension();
        String newSignature = signature(def.getName(), dim);

        // Migration: if a previous signature at a different table exists, drop that stale table so
        // we never accumulate mismatched-dimension vectors.
        dropStaleTables(dim);

        VectorStore store = vectorStoreResolver.resolve(tableFor(dim), dim, def);

        // Clear the current table's contents before a full rebuild (idempotent rebuild).
        truncateTable(tableFor(dim));

        List<Document> docs = new ArrayList<>();
        long total = 0;

        for (ToolDefinition t : atomicRepo.findAll()) {
            total++;
            if (indexable(t.isEnabled(), t.getDescription())) {
                docs.add(toDoc("atomic", t.getToolId(), t.getName(),
                        embeddingText(t.getName(), t.getDescription())));
            }
        }
        for (CompositeToolDefinition c : compositeRepo.findAll()) {
            total++;
            if (indexable(c.isEnabled(), c.getDescription())) {
                docs.add(toDoc("composite", c.getCompositeToolId(), c.getName(),
                        embeddingText(c.getName(), c.getDescription())));
            }
        }

        if (!docs.isEmpty()) {
            store.add(docs); // single batched embedding round-trip
        }

        currentSignature.set(newSignature);
        lastReindexAt = LocalDateTime.now();
        clearError();
        log.info("Reindexed tool retrieval index: {} of {} tool(s) indexed into {} (sig={})",
                docs.size(), total, tableFor(dim), newSignature);
        return docs.size();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Query-time retrieval (Phase 5 recall step)
    // ══════════════════════════════════════════════════════════════════════════

    public List<ToolCandidate> retrieve(String userRequest, int topK) {
        return retrieve(userRequest, topK, SIMILARITY_THRESHOLD);
    }

    /**
     * Retrieve candidate tools, allowing the caller to override the similarity floor. Callers that need
     * stricter matching (e.g. the VISUALIZE dashboard builder, to avoid binding widgets to loosely
     * related tools) pass a higher threshold; the default planning path keeps {@link #SIMILARITY_THRESHOLD}.
     */
    public List<ToolCandidate> retrieve(String userRequest, int topK, double similarityThreshold) {
        if (userRequest == null || userRequest.isBlank()) return List.of();
        VectorStore store = toolIndexStore();
        if (store == null) {
            log.warn("Tool retrieval requested but no embedding model configured — returning empty candidates");
            return List.of();
        }
        int k = topK > 0 ? topK : DEFAULT_TOP_K;
        List<Document> hits;
        try {
            hits = store.similaritySearch(
                    SearchRequest.builder()
                            .query(userRequest)
                            .topK(k)
                            .similarityThreshold(similarityThreshold)
                            .build());
        } catch (Exception e) {
            log.error("Tool similarity search failed: {}", e.getMessage(), e);
            return List.of();
        }
        if (hits == null || hits.isEmpty()) return List.of();

        List<ToolCandidate> candidates = new ArrayList<>();
        for (Document d : hits) {
            Map<String, Object> md = d.getMetadata();
            String toolId = str(md.get("tool_id"));
            if (toolId == null) continue;
            candidates.add(ToolCandidate.builder()
                    .toolId(toolId)
                    .toolType(str(md.getOrDefault("tool_type", "unknown")))
                    .name(str(md.get("name")))
                    .description(d.getText())
                    .score(d.getScore() != null ? d.getScore() : 0.0)
                    .build());
        }
        log.info("Tool retrieval: query=\"{}\" → {} candidate(s) above threshold {}",
                truncate(userRequest, 80), candidates.size(), similarityThreshold);
        return candidates;
    }

    public List<ToolCandidate> retrieve(String userRequest) {
        return retrieve(userRequest, DEFAULT_TOP_K);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Auto-reindex hook (called when the default embedding model changes) + health
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Called when the default embedding model is (re)configured. If the resulting signature differs
     * from what the index was last built against, rebuild — this backfills a first-ever default and
     * migrates on a model/dimension swap. Never throws (best-effort background reconciliation).
     */
    public void onDefaultEmbeddingModelChanged() {
        try {
            Optional<AiModelConfig> defOpt = modelResolver.defaultEmbeddingConfig();
            if (defOpt.isEmpty() || defOpt.get().getDimension() == null) {
                log.info("Embedding default changed but none usable yet — tool index left as-is");
                return;
            }
            AiModelConfig def = defOpt.get();
            String newSig = signature(def.getName(), def.getDimension());
            if (newSig.equals(currentSignature.get())) {
                log.debug("Embedding default unchanged for tool index (sig={})", newSig);
                return;
            }
            log.info("Embedding default changed (sig {} → {}) — rebuilding tool index",
                    currentSignature.get(), newSig);
            reindexAll();
        } catch (Exception e) {
            recordError("Auto-reindex after embedding change failed: " + e.getMessage());
            log.error("Auto-reindex after embedding-model change failed: {}", e.getMessage(), e);
        }
    }

    public IndexHealth health() {
        Optional<AiModelConfig> defOpt = modelResolver.defaultEmbeddingConfig();
        boolean configured = defOpt.isPresent() && defOpt.get().getDimension() != null;
        String table = configured ? tableFor(defOpt.get().getDimension()) : null;
        long count = (configured && vectorStoreResolver.tableExists(table))
                ? vectorStoreResolver.getRowCount(table) : 0;
        return IndexHealth.builder()
                .embeddingConfigured(configured)
                .activeTable(table)
                .signature(currentSignature.get())
                .indexedCount(count)
                .lastError(lastError)
                .lastErrorAt(lastErrorAt)
                .lastReindexAt(lastReindexAt)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    /** Resolve the tool-index vector store for the CURRENT default embedding dimension, or null. */
    private VectorStore toolIndexStore() {
        Optional<AiModelConfig> defOpt = modelResolver.defaultEmbeddingConfig();
        if (defOpt.isEmpty()) return null;
        AiModelConfig def = defOpt.get();
        Integer dim = def.getDimension();
        if (dim == null) {
            log.warn("Default embedding '{}' has no dimension — cannot build tool index", def.getName());
            return null;
        }
        // Track signature so query/index always agree; if a new default sneaks in without a
        // reindex, subsequent writes still go to the correct dimension-specific table.
        currentSignatureCompareAndInit(signature(def.getName(), dim));
        return vectorStoreResolver.resolve(tableFor(dim), dim, def);
    }

    private void currentSignatureCompareAndInit(String sig) {
        currentSignature.compareAndSet(null, sig);
    }

    private String activeTableName() {
        return modelResolver.defaultEmbeddingConfig()
                .map(AiModelConfig::getDimension)
                .map(this::tableFor)
                .orElse(TOOL_INDEX_BASE);
    }

    private String tableFor(int dim) {
        return TOOL_INDEX_BASE + "_" + dim;
    }

    /** Drop any {@code ai_tool_index_*} tables whose dimension differs from the current one. */
    private void dropStaleTables(int keepDim) {
        try {
            List<String> tables = jdbcTemplate.queryForList(
                    "SELECT table_name FROM information_schema.tables " +
                    "WHERE table_schema='public' AND table_name LIKE ?",
                    String.class, TOOL_INDEX_BASE + "_%");
            String keep = tableFor(keepDim);
            for (String t : tables) {
                if (!t.equalsIgnoreCase(keep)) {
                    log.warn("Dropping stale tool index table '{}' (keeping '{}')", t, keep);
                    vectorStoreResolver.dropTable(t);
                }
            }
        } catch (Exception e) {
            log.warn("Could not enumerate/drop stale tool index tables: {}", e.getMessage());
        }
    }

    private void truncateTable(String table) {
        try {
            if (vectorStoreResolver.tableExists(table)) {
                jdbcTemplate.execute("TRUNCATE TABLE " + sanitize(table));
            }
        } catch (Exception e) {
            log.warn("Could not truncate tool index table '{}': {}", table, e.getMessage());
        }
    }

    private Document toDoc(String toolType, String toolId, String name, String text) {
        return new Document(text, Map.of(
                "tool_id", toolId,
                "tool_type", toolType,
                "name", nullSafe(name),
                "enabled", true));
    }

    private boolean indexable(boolean enabled, String description) {
        return enabled && description != null && !description.isBlank();
    }

    private String embeddingText(String name, String description) {
        String n = nullSafe(name);
        String d = nullSafe(description);
        return (n.isBlank() ? "" : n + "\n") + d;
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            // No active transaction (e.g. called from a background job) — run immediately.
            action.run();
        }
    }

    private String signature(String modelName, int dim) {
        return nullSafe(modelName) + "|" + dim;
    }

    private void recordError(String msg) {
        this.lastError = msg;
        this.lastErrorAt = LocalDateTime.now();
    }

    private void clearError() {
        this.lastError = null;
        this.lastErrorAt = null;
    }

    private static String sanitize(String tableName) {
        if (tableName == null || !tableName.matches("^[a-zA-Z_][a-zA-Z0-9_]*$")) {
            throw new IllegalArgumentException("Invalid table name: " + tableName);
        }
        return tableName;
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
