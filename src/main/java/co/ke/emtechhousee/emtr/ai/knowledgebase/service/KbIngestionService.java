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

/**
 * Orchestrates the full knowledge-base ingestion pipeline.
 *
 * <h3>What it does</h3>
 * <ol>
 *   <li>Finds every {@code .md} file under {@code classpath:knowledge-base/}.</li>
 *   <li>Passes each file to {@link MarkdownChunker} to split it into H2 sections.</li>
 *   <li>For each section, computes a SHA-256 hash and compares it against the registry.</li>
 *   <li>Skips unchanged sections, re-embeds changed ones, embeds new ones.</li>
 *   <li>Marks sections that were deleted from the source file as inactive and removes their vectors.</li>
 * </ol>
 *
 * <h3>Embedding</h3>
 * Embedding is delegated to Spring AI's {@link VectorStore}, which internally calls the
 * configured {@code EmbeddingModel} (bge-m3 via Ollama). No Ollama SDK is called directly.
 *
 * <h3>Force flag</h3>
 * Pass {@code force=true} to re-embed everything regardless of hash. Use this after
 * switching to a different embedding model, since vectors from different models are incomparable.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class KbIngestionService {

    /**
     * Spring AI abstraction for the pgvector store.
     * Calling {@code vectorStore.add()} triggers embedding via Ollama and stores the result.
     */
    private final VectorStore vectorStore;

    /** Tracks which chunks have been embedded and their content hashes. */
    private final KbChunkRegistryRepository registry;

    /** Provides the active embedding model name and dimension for provenance recording. */
    private final AiProperties aiProperties;

    /** Splits Markdown files into H2-level chunks. */
    private final MarkdownChunker chunker;

    /**
     * Spring's application context doubles as a resource loader.
     * Used to find all {@code .md} files on the classpath at runtime.
     */
    private final ApplicationContext applicationContext;

    // ──────────────────────────────────────────────────────────────────────────
    // Public API
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Scans {@code classpath:knowledge-base/} for all Markdown files and ingests each one.
     * Files that fail are logged and skipped so a single bad file doesn't abort the whole run.
     *
     * @param force when {@code true}, bypasses the hash check and re-embeds every chunk.
     *              Use after switching the embedding model (bge-m3 → something else).
     * @return one {@link IngestResult} per file processed
     * @throws IOException if the classpath scan itself fails
     */
    public List<IngestResult> ingestAll(boolean force) throws IOException {
        Resource[] resources = applicationContext.getResources("classpath:knowledge-base/**/*.md");
        List<IngestResult> results = new ArrayList<>();

        log.info("Starting knowledge-base ingest — {} file(s) found, force={}", resources.length, force);

        for (Resource resource : resources) {
            try {
                String relativePath = extractRelativePath(resource);
                String content = readResource(resource);
                results.add(ingestDocument(content, relativePath, force));
            } catch (Exception e) {
                log.error("Skipping {} due to error: {}", resource.getFilename(), e.getMessage(), e);
            }
        }

        int totalCreated  = results.stream().mapToInt(IngestResult::getCreated).sum();
        int totalUpdated  = results.stream().mapToInt(IngestResult::getUpdated).sum();
        int totalSkipped  = results.stream().mapToInt(IngestResult::getSkipped).sum();
        int totalDeactivated = results.stream().mapToInt(IngestResult::getDeactivated).sum();

        log.info("Ingest complete — files={} created={} updated={} skipped={} deactivated={}",
                results.size(), totalCreated, totalUpdated, totalSkipped, totalDeactivated);

        return results;
    }

    /**
     * Ingests a single Markdown document.
     *
     * <p>For each H2 section in the file:
     * <ul>
     *   <li><b>Hash matches</b> → skip (nothing changed).</li>
     *   <li><b>Hash differs</b> → delete old vector from pgvector, re-embed, update registry.</li>
     *   <li><b>No registry row</b> → embed for the first time and create registry row.</li>
     * </ul>
     * After processing all current sections, any previously active sections that are no
     * longer in the file are deactivated and their vectors removed.
     *
     * @param content      full Markdown text of the file
     * @param relativePath path relative to the knowledge-base root, e.g.
     *                     {@code "system-configurations/summary-configurations.user-guide.md"}
     * @param force        bypass hash check and re-embed everything
     * @return summary of what was created, updated, skipped, and deactivated
     */
    public IngestResult ingestDocument(String content, String relativePath, boolean force) {
        List<ChunkDocument> chunks = chunker.chunk(content, relativePath);

        if (chunks.isEmpty()) {
            log.warn("No H2 sections found in {} — skipping", relativePath);
            String docId = relativePath.replaceAll("\\.md$", "").replace("\\", "/");
            return IngestResult.builder().docId(docId).build();
        }

        String docId = chunks.get(0).getDocId();
        int created = 0, updated = 0, skipped = 0;
        Set<String> processedSections = new HashSet<>();

        for (ChunkDocument chunk : chunks) {
            processedSections.add(chunk.getSection());
            String hash = sha256(chunk.getRawContent());
            Optional<KbChunkRegistry> existing = registry.findByDocIdAndSection(chunk.getDocId(), chunk.getSection());

            if (existing.isPresent()) {
                KbChunkRegistry reg = existing.get();
                boolean hashMatch  = reg.getContentHash().equals(hash);
                boolean modelMatch = reg.getEmbeddingModel().equals(aiProperties.getEmbedding().getModel());

                if (hashMatch && modelMatch && !force) {
                    // Content and model are unchanged — nothing to do
                    skipped++;
                    continue;
                }

                // Re-embed: remove the stale vector first, then store the new one
                deleteVector(reg.getVectorId());
                UUID newVectorId = embedChunk(chunk);

                reg.setContentHash(hash);
                reg.setVectorId(newVectorId);
                reg.setLastIngested(LocalDateTime.now());
                reg.setEmbeddingModel(aiProperties.getEmbedding().getModel());
                reg.setEmbeddingDim(aiProperties.getEmbedding().getDimension());
                reg.setActive(true);
                registry.save(reg);
                updated++;

            } else {
                // First time we've seen this section — embed and register
                UUID vectorId = embedChunk(chunk);
                registry.save(KbChunkRegistry.builder()
                        .docId(chunk.getDocId())
                        .section(chunk.getSection())
                        .contentHash(hash)
                        .vectorId(vectorId)
                        .lastIngested(LocalDateTime.now())
                        .embeddingModel(aiProperties.getEmbedding().getModel())
                        .embeddingDim(aiProperties.getEmbedding().getDimension())
                        .active(true)
                        .build());
                created++;
            }
        }

        // Clean up sections that were deleted from the source file
        int deactivated = deactivateRemovedSections(docId, processedSections);

        log.info("[{}] created={} updated={} skipped={} deactivated={}",
                docId, created, updated, skipped, deactivated);

        return IngestResult.builder()
                .docId(docId)
                .created(created)
                .updated(updated)
                .skipped(skipped)
                .deactivated(deactivated)
                .build();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Private helpers
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Sends a chunk's embed text to the vector store, which calls Ollama/bge-m3
     * internally and stores the resulting 1024-dim vector in pgvector.
     *
     * <p>We generate the UUID ourselves so we can save it in {@code kb_chunk_registry.vector_id}
     * before the transaction closes — this lets us look up and delete the vector later.
     *
     * @param chunk the chunk to embed
     * @return UUID of the newly created row in {@code vector_store}
     */
    private UUID embedChunk(ChunkDocument chunk) {
        String id = UUID.randomUUID().toString();
        // Document is the Spring AI unit — content + metadata, stored together in pgvector
        Document doc = new Document(id, chunk.getEmbedContent(), chunk.getMetadata());
        vectorStore.add(List.of(doc));
        return UUID.fromString(id);
    }

    /**
     * Deletes a vector from the pgvector {@code vector_store} table by its row UUID.
     * Called before re-embedding a changed section so stale vectors don't accumulate.
     *
     * @param vectorId the UUID of the row to delete; does nothing if {@code null}
     */
    private void deleteVector(UUID vectorId) {
        if (vectorId != null) {
            vectorStore.delete(List.of(vectorId.toString()));
        }
    }

    /**
     * Marks as inactive any registry rows for {@code docId} whose section heading
     * is no longer present in the current version of the file.
     * Their pgvector rows are also deleted so storage doesn't grow unboundedly.
     *
     * @param docId             the document being ingested
     * @param presentSections   set of H2 headings found in the current file version
     * @return number of rows deactivated
     */
    private int deactivateRemovedSections(String docId, Set<String> presentSections) {
        List<KbChunkRegistry> allRows = registry.findByDocId(docId);
        int count = 0;

        for (KbChunkRegistry row : allRows) {
            if (row.isActive() && !presentSections.contains(row.getSection())) {
                deleteVector(row.getVectorId());
                row.setActive(false);
                row.setVectorId(null);
                registry.save(row);
                count++;
                log.debug("Deactivated removed section [{} > {}]", docId, row.getSection());
            }
        }

        return count;
    }

    /**
     * Computes a SHA-256 hex digest of the given text.
     * Used to fingerprint chunk content so unchanged sections can be skipped on re-ingest.
     *
     * @param text the string to hash
     * @return 64-character lowercase hex string
     */
    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hashBytes) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is guaranteed by the Java spec — this branch is unreachable
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * Reads the full text content of a Spring {@link Resource}.
     * Works for both file-system resources (IDE) and classpath-in-JAR resources (production).
     *
     * @param resource the resource to read
     * @return file content as a UTF-8 string
     * @throws IOException if the resource cannot be read
     */
    private String readResource(Resource resource) throws IOException {
        try (InputStream is = resource.getInputStream()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Extracts the path component relative to the {@code knowledge-base/} directory
     * from a Spring Resource URI.
     *
     * <p>Example input URI:  {@code "file:/.../.../knowledge-base/system-configurations/foo.user-guide.md"}<br>
     * Example output:        {@code "system-configurations/foo.user-guide.md"}
     *
     * @param resource the resource to extract the path from
     * @return relative path string
     * @throws IOException if the resource URI cannot be resolved
     */
    private String extractRelativePath(Resource resource) throws IOException {
        String uri = resource.getURI().toString().replace("\\", "/");
        int idx = uri.indexOf("knowledge-base/");
        return idx >= 0 ? uri.substring(idx + "knowledge-base/".length()) : resource.getFilename();
    }
}
