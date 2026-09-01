package co.ke.emtechhousee.emtr.ai.knowledgebase.service;

import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.model.ChunkDocument;
import co.ke.emtechhousee.emtr.ai.knowledgebase.model.IngestResult;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Orchestrates the full knowledge-base ingestion pipeline.
 *
 * <h3>Global batch design</h3>
 * The pipeline works in five passes over ALL files at once — not file by file.
 *
 * <ol>
 *   <li><b>Scan + Chunk</b> — read every {@code .md} file and split it into H2-level
 *       {@link ChunkDocument} objects.  All files are processed before any DB work begins.</li>
 *   <li><b>Load registry</b> — one {@code SELECT *} loads the entire {@code kb_chunk_registry}
 *       table into memory, keyed by {@code (docId, section)}.</li>
 *   <li><b>Classify</b> — compare SHA-256 hashes in memory.  No DB queries needed.
 *       Output: chunks to embed, stale vector IDs to delete, skip counts.</li>
 *   <li><b>Embed</b> — one {@code vectorStore.delete()} removes all stale vectors.
 *       One {@code vectorStore.add(allDocs)} embeds every new/changed chunk and issues
 *       a single batch INSERT into pgvector — regardless of how many files or chunks.</li>
 *   <li><b>Persist</b> — one {@code registry.saveAll()} writes every new/updated/deactivated
 *       registry row in a single transaction.</li>
 * </ol>
 *
 * <h3>DB round-trips: before vs after</h3>
 * <pre>
 *   Operation                  Before (per-file)   After (global batch)
 *   ─────────────────────────  ─────────────────   ────────────────────
 *   registry SELECT            26 (one per file)   1
 *   vectorStore.delete         up to 26            1
 *   vectorStore.add / INSERT   26                  1
 *   registry saveAll           26                  1
 *   deactivate vectorStore.delete  up to 26        1
 *   deactivate registry saveAll   up to 26         1
 *   ─────────────────────────────────────────────────────────────────
 *   Total DB round-trips       up to 156           6
 * </pre>
 *
 * <h3>Ollama — the remaining bottleneck</h3>
 * bge-m3 processes one embedding request at a time (GPU constraint).
 * {@code vectorStore.add(N docs)} still makes N sequential Ollama HTTP calls.
 * That cannot be eliminated without running multiple Ollama instances.
 * Everything else that surrounded those calls is now a fixed overhead of 6 operations.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class KbIngestionService {

    private final VectorStore vectorStore;
    private final KbChunkRegistryRepository registry;
    private final AiProperties aiProperties;
    private final MarkdownChunker chunker;
    private final ApplicationContext applicationContext;
    private final co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver modelResolver;

    // ──────────────────────────────────────────────────────────────────────────
    // Record used internally to carry work items through the pipeline
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Represents one chunk that needs embedding.
     *
     * @param chunk       the source chunk with its embed text and metadata
     * @param hash        SHA-256 of the raw content — stored in the registry
     * @param vectorId    pre-generated UUID for the new pgvector row
     * @param existingRow the current registry row if this is an update, {@code null} if new
     */
    private record ChunkWork(ChunkDocument chunk, String hash, String vectorId, KbChunkRegistry existingRow) {}

    // ──────────────────────────────────────────────────────────────────────────
    // Public API
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Scans all {@code .md} files under {@code classpath:knowledge-base/} and ingests them
     * in a single global batch — one DB round-trip per major operation regardless of file count.
     *
     * @param force when {@code true}, re-embeds every chunk regardless of its hash.
     *              Use after switching the embedding model — vectors from different models
     *              cannot be compared and will silently return wrong results.
     * @return one {@link IngestResult} per file processed, in scan order
     * @throws IOException if the classpath scan fails
     */
    public List<IngestResult> ingestAll(boolean force) throws IOException {
        // Gate on the registry's default embedding (Section 10.5): refuse to ingest unless a
        // default embedding model is configured and dimension-compatible with the live index.
        modelResolver.ingestionVectorStore();

        Resource[] resources = applicationContext.getResources("classpath:knowledge-base/**/*.md");
        log.info("=== Ingest start — {} file(s) found, force={} ===", resources.length, force);

        // ── Pass 1: Scan + Chunk ─────────────────────────────────────────────
        // Read every file and split into H2 sections.  Failures skip the file but
        // do not abort the whole run — partial ingests are better than none.
        List<ChunkDocument> allChunks  = new ArrayList<>();
        List<String>        failedFiles = new ArrayList<>();
        // Preserve file order so IngestResults are returned in a predictable sequence
        Set<String> orderedDocIds = new LinkedHashSet<>();

        for (Resource resource : resources) {
            try {
                String relativePath = extractRelativePath(resource);
                String content      = readResource(resource);
                List<ChunkDocument> fileChunks = chunker.chunk(content, relativePath);

                if (fileChunks.isEmpty()) {
                    log.warn("No H2 sections in {} — skipping", resource.getFilename());
                    continue;
                }

                allChunks.addAll(fileChunks);
                orderedDocIds.add(fileChunks.get(0).getDocId());

            } catch (Exception e) {
                log.error("Failed to read/chunk {} — skipping: {}", resource.getFilename(), e.getMessage(), e);
                failedFiles.add(resource.getFilename());
            }
        }

        log.info("Pass 1 complete — {} chunk(s) across {} doc(s) ({} file(s) failed)",
                allChunks.size(), orderedDocIds.size(), failedFiles.size());

        if (allChunks.isEmpty()) {
            log.warn("No chunks to embed — ingest complete (nothing to do)");
            return List.of();
        }

        // ── Pass 2: Load registry ────────────────────────────────────────────
        // ONE query for the entire registry — no per-file lookups.
        // Key structure: docId → (section → KbChunkRegistry)
        Map<String, Map<String, KbChunkRegistry>> registryIndex = registry.findAll()
                .stream()
                .collect(Collectors.groupingBy(
                        KbChunkRegistry::getDocId,
                        Collectors.toMap(KbChunkRegistry::getSection, r -> r)
                ));

        log.info("Pass 2 complete — {} existing registry row(s) loaded", registryIndex.values()
                .stream().mapToLong(Map::size).sum());

        // ── Pass 3: Classify ─────────────────────────────────────────────────
        // Pure in-memory: compare hashes, identify what needs embedding.
        String  embeddingModel = aiProperties.getEmbedding().getModel();
        int     embeddingDim   = aiProperties.getEmbedding().getDimension();

        List<ChunkWork> toEmbed        = new ArrayList<>();
        List<UUID>      staleVectorIds = new ArrayList<>();

        // Per-docId counters for IngestResult — initialise all to 0
        Map<String, Integer> createdPerDoc  = new LinkedHashMap<>();
        Map<String, Integer> updatedPerDoc  = new LinkedHashMap<>();
        Map<String, Integer> skippedPerDoc  = new LinkedHashMap<>();
        orderedDocIds.forEach(id -> { createdPerDoc.put(id, 0); updatedPerDoc.put(id, 0); skippedPerDoc.put(id, 0); });

        // The compound key we'll use for deactivation: "docId||section"
        Set<String> presentChunkKeys = new HashSet<>();

        for (ChunkDocument chunk : allChunks) {
            String docId = chunk.getDocId();
            presentChunkKeys.add(docId + "||" + chunk.getSection());

            String hash = sha256(chunk.getRawContent());
            KbChunkRegistry existingRow = registryIndex
                    .getOrDefault(docId, Map.of())
                    .get(chunk.getSection());

            if (existingRow != null) {
                boolean sameHash  = existingRow.getContentHash().equals(hash);
                boolean sameModel = existingRow.getEmbeddingModel().equals(embeddingModel);

                if (sameHash && sameModel && !force) {
                    skippedPerDoc.merge(docId, 1, Integer::sum);
                    continue;
                }

                // Changed or forced — queue old vector for deletion
                if (existingRow.getVectorId() != null) {
                    staleVectorIds.add(existingRow.getVectorId());
                }
                updatedPerDoc.merge(docId, 1, Integer::sum);
            } else {
                createdPerDoc.merge(docId, 1, Integer::sum);
            }

            toEmbed.add(new ChunkWork(chunk, hash, UUID.randomUUID().toString(), existingRow));
        }

        int totalSkipped = skippedPerDoc.values().stream().mapToInt(i -> i).sum();
        log.info("Pass 3 complete — toEmbed={} stale={} skipped={}",
                toEmbed.size(), staleVectorIds.size(), totalSkipped);

        // ── Pass 4: Embed ─────────────────────────────────────────────────────
        // Delete all stale vectors in ONE call.
        // Embed all new/changed chunks in ONE vectorStore.add() → ONE pgvector batch INSERT.
        if (!staleVectorIds.isEmpty()) {
            vectorStore.delete(staleVectorIds.stream().map(UUID::toString).toList());
            log.info("Deleted {} stale vector(s)", staleVectorIds.size());
        }

        if (!toEmbed.isEmpty()) {
            List<Document> docs = toEmbed.stream()
                    .map(w -> new Document(w.vectorId(), w.chunk().getEmbedContent(), w.chunk().getMetadata()))
                    .toList();

            log.info("Pass 4 — calling vectorStore.add({} doc(s)) across all files — one pgvector INSERT follows",
                    docs.size());
            long t0 = System.currentTimeMillis();
            vectorStore.add(docs);
            log.info("Pass 4 complete — embedded {} chunk(s) in {}ms", docs.size(), System.currentTimeMillis() - t0);
        }

        // ── Pass 5: Persist ───────────────────────────────────────────────────
        // Build all registry rows (new + updated + deactivated) and write in ONE saveAll().
        LocalDateTime now       = LocalDateTime.now();
        List<KbChunkRegistry> rowsToSave = new ArrayList<>();

        for (ChunkWork work : toEmbed) {
            UUID newVectorId = UUID.fromString(work.vectorId());

            if (work.existingRow() == null) {
                // New section — create registry row
                rowsToSave.add(KbChunkRegistry.builder()
                        .docId(work.chunk().getDocId())
                        .section(work.chunk().getSection())
                        .contentHash(work.hash())
                        .vectorId(newVectorId)
                        .lastIngested(now)
                        .embeddingModel(embeddingModel)
                        .embeddingDim(embeddingDim)
                        .active(true)
                        .build());
            } else {
                // Updated section — mutate the JPA-tracked entity in-place
                KbChunkRegistry reg = work.existingRow();
                reg.setContentHash(work.hash());
                reg.setVectorId(newVectorId);
                reg.setLastIngested(now);
                reg.setEmbeddingModel(embeddingModel);
                reg.setEmbeddingDim(embeddingDim);
                reg.setActive(true);
                rowsToSave.add(reg);
            }
        }

        // Detect sections that were removed from source files entirely:
        // any registry row whose (docId, section) key is not in the current file set.
        Map<String, Long> deactivatedPerDoc = new HashMap<>();
        List<KbChunkRegistry> toDeactivate = registryIndex.values().stream()
                .flatMap(sectionMap -> sectionMap.values().stream())
                .filter(row -> row.isActive()
                        && !presentChunkKeys.contains(row.getDocId() + "||" + row.getSection()))
                .toList();

        if (!toDeactivate.isEmpty()) {
            // Batch delete their vectors
            List<String> removedVectorIds = toDeactivate.stream()
                    .filter(r -> r.getVectorId() != null)
                    .map(r -> r.getVectorId().toString())
                    .toList();
            if (!removedVectorIds.isEmpty()) {
                vectorStore.delete(removedVectorIds);
            }

            // Mark inactive, collect per-doc counts, add to the save batch
            toDeactivate.forEach(row -> {
                row.setActive(false);
                row.setVectorId(null);
                deactivatedPerDoc.merge(row.getDocId(), 1L, Long::sum);
            });
            rowsToSave.addAll(toDeactivate);

            log.info("Queued {} removed section(s) for deactivation", toDeactivate.size());
        }

        // Write everything in ONE saveAll()
        if (!rowsToSave.isEmpty()) {
            registry.saveAll(rowsToSave);
            log.info("Pass 5 complete — {} registry row(s) persisted in one saveAll()", rowsToSave.size());
        }

        // ── Build results ─────────────────────────────────────────────────────
        List<IngestResult> results = orderedDocIds.stream()
                .map(docId -> IngestResult.builder()
                        .docId(docId)
                        .created(createdPerDoc.getOrDefault(docId, 0))
                        .updated(updatedPerDoc.getOrDefault(docId, 0))
                        .skipped(skippedPerDoc.getOrDefault(docId, 0))
                        .deactivated((int)(long) deactivatedPerDoc.getOrDefault(docId, 0L))
                        .build())
                .toList();

        int totalCreated     = createdPerDoc.values().stream().mapToInt(i -> i).sum();
        int totalUpdated     = updatedPerDoc.values().stream().mapToInt(i -> i).sum();
        int totalDeactivated = toDeactivate.size();

        log.info("=== Ingest complete — files={} chunks={} created={} updated={} skipped={} deactivated={} ===",
                orderedDocIds.size(), allChunks.size(),
                totalCreated, totalUpdated, totalSkipped, totalDeactivated);

        return results;
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Private helpers
    // ──────────────────────────────────────────────────────────────────────────

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hashBytes) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String readResource(Resource resource) throws IOException {
        try (InputStream is = resource.getInputStream()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private String extractRelativePath(Resource resource) throws IOException {
        String uri = resource.getURI().toString().replace("\\", "/");
        int idx = uri.indexOf("knowledge-base/");
        return idx >= 0 ? uri.substring(idx + "knowledge-base/".length()) : resource.getFilename();
    }
}
