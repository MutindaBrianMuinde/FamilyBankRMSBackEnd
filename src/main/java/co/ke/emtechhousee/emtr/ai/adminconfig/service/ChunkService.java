package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ChunkDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiConfigAuditRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbDocumentRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbDocumentRegistryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service for chunk operations: view, edit, delete.
 * 
 * <p>Provides CRUD operations on document chunks with re-embedding on update.
 * Used by the admin UI chunk viewer component.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChunkService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final KbChunkRegistryRepository chunkRegistry;
    private final KbDocumentRegistryRepository docRegistry;
    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final AiProperties aiProperties;
    private final AiConfigAuditRepository auditRepo;
    private final ModelResolver modelResolver;
    private final co.ke.emtechhousee.emtr.ai.knowledgebase.service.KbFileStore fileStore;

    // ══════════════════════════════════════════════════════════════════════════
    // READ OPERATIONS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Get all chunks for a document by docId.
     */
    @Transactional(readOnly = true)
    public DocumentChunksResponse getChunksByDocId(String docId) {
        log.debug("Fetching chunks for docId: {}", docId);
        
        KbDocumentRegistry doc = docRegistry.findByDocId(docId)
                .orElseThrow(() -> new NoSuchElementException("Document not found: " + docId));
        
        List<KbChunkRegistry> chunks = chunkRegistry.findByDocId(docId);
        
        List<ChunkSummaryDto> summaries = chunks.stream()
                .sorted(Comparator.comparing(KbChunkRegistry::getSection))
                .map(this::toSummary)
                .toList();
        
        int activeCount = (int) chunks.stream().filter(KbChunkRegistry::isActive).count();
        
        return new DocumentChunksResponse(
                docId,
                doc.getFileName(),
                doc.getDocType(),
                chunks.size(),
                activeCount,
                summaries
        );
    }

    /**
     * Get detailed chunk info including content from vector_store.
     */
    @Transactional(readOnly = true)
    public ChunkDetailDto getChunkById(UUID chunkId) {
        log.debug("Fetching chunk detail for id: {}", chunkId);
        
        KbChunkRegistry chunk = chunkRegistry.findById(chunkId)
                .orElseThrow(() -> new NoSuchElementException("Chunk not found: " + chunkId));
        
        // Fetch content from vector_store
        String content = fetchContentFromVectorStore(chunk.getVectorId());
        
        return new ChunkDetailDto(
                chunk.getId().toString(),
                chunk.getDocId(),
                chunk.getSection(),
                content,
                content != null ? content.length() : 0,
                chunk.getContentHash(),
                chunk.getVectorId() != null ? chunk.getVectorId().toString() : null,
                chunk.getEmbeddingModel(),
                chunk.getEmbeddingDim(),
                fmt(chunk.getLastIngested()),
                chunk.isActive()
        );
    }

    /**
     * Fetch chunk content from the vector_store table by vector ID.
     * Spring AI's PgVector schema: id (uuid), content (text), metadata (json), embedding (vector)
     */
    private String fetchContentFromVectorStore(UUID vectorId) {
        if (vectorId == null) {
            log.debug("vectorId is null, cannot fetch content");
            return null;
        }
        try {
            // Cast explicitly to uuid for PostgreSQL
            String content = jdbcTemplate.queryForObject(
                    "SELECT content FROM vector_store WHERE id = ?::uuid",
                    String.class,
                    vectorId.toString()
            );
            log.debug("Fetched content for vector {}: {} chars", vectorId, 
                    content != null ? content.length() : 0);
            return content;
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            log.warn("No vector_store row found for id {}", vectorId);
            return null;
        } catch (Exception e) {
            log.error("Failed to fetch content for vector {}: {} - {}", 
                    vectorId, e.getClass().getSimpleName(), e.getMessage());
            return null;
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // UPDATE OPERATIONS (with re-embedding)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Update a chunk's content and re-embed it.
     * 
     * <p>Flow:
     * <ol>
     *   <li>Delete old vector from vector_store</li>
     *   <li>Create new Document with updated content</li>
     *   <li>Embed via vectorStore.add()</li>
     *   <li>Update registry entry with new hash and vector ID</li>
     * </ol>
     */
    @Transactional
    public ChunkUpdateResponse updateChunk(UUID chunkId, ChunkUpdateRequest request) {
        log.info("Updating chunk {} with new content ({} chars)", chunkId, 
                request.content() != null ? request.content().length() : 0);
        
        // Validate
        if (request.content() == null || request.content().isBlank()) {
            throw new IllegalArgumentException("Content cannot be empty");
        }
        
        KbChunkRegistry chunk = chunkRegistry.findById(chunkId)
                .orElseThrow(() -> new NoSuchElementException("Chunk not found: " + chunkId));
        
        // Ensure the embedding model is loaded
        modelResolver.ingestionVectorStore();
        
        // Step 1: Delete old vector
        if (chunk.getVectorId() != null) {
            log.debug("Deleting old vector: {}", chunk.getVectorId());
            try {
                vectorStore.delete(List.of(chunk.getVectorId().toString()));
            } catch (Exception e) {
                log.warn("Could not delete old vector {}: {}", chunk.getVectorId(), e.getMessage());
            }
        }
        
        // Step 2: Create new vector ID and embed
        String newVectorId = UUID.randomUUID().toString();
        String newContentHash = sha256(request.content());
        LocalDateTime now = LocalDateTime.now();
        
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("doc_id", chunk.getDocId());
        metadata.put("section", chunk.getSection());
        metadata.put("source", "client");
        
        // Fetch doc type from document registry
        docRegistry.findByDocId(chunk.getDocId())
                .ifPresent(doc -> metadata.put("doc_type", doc.getDocType()));
        
        Document doc = new Document(newVectorId, request.content(), metadata);
        
        log.debug("Embedding updated content...");
        long start = System.currentTimeMillis();
        vectorStore.add(List.of(doc));
        log.debug("Embedded in {}ms", System.currentTimeMillis() - start);
        
        // Step 3: Update registry
        chunk.setContentHash(newContentHash);
        chunk.setVectorId(UUID.fromString(newVectorId));
        chunk.setLastIngested(now);
        chunk.setEmbeddingModel(aiProperties.getEmbedding().getModel());
        chunk.setEmbeddingDim(aiProperties.getEmbedding().getDimension());
        chunk.setActive(true);
        
        chunkRegistry.save(chunk);
        
        // Audit
        audit("Updated chunk",
                chunk.getDocId() + " / " + chunk.getSection() + " (" + request.content().length() + " chars)");
        
        log.info("Chunk {} updated and re-embedded successfully", chunkId);
        
        return new ChunkUpdateResponse(
                chunkId.toString(),
                "Chunk updated and re-embedded successfully",
                newContentHash,
                newVectorId,
                fmt(now)
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // DELETE OPERATIONS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Delete a single chunk and its vector.
     */
    @Transactional
    public DeleteResponse deleteChunk(UUID chunkId) {
        log.info("Deleting chunk: {}", chunkId);
        
        KbChunkRegistry chunk = chunkRegistry.findById(chunkId)
                .orElseThrow(() -> new NoSuchElementException("Chunk not found: " + chunkId));
        
        int vectorsDeleted = 0;
        
        // Delete vector from vector_store
        if (chunk.getVectorId() != null) {
            try {
                vectorStore.delete(List.of(chunk.getVectorId().toString()));
                vectorsDeleted = 1;
                log.debug("Deleted vector: {}", chunk.getVectorId());
            } catch (Exception e) {
                log.warn("Could not delete vector {}: {}", chunk.getVectorId(), e.getMessage());
            }
        }
        
        String docId = chunk.getDocId();
        String section = chunk.getSection();
        
        // Delete registry entry
        chunkRegistry.delete(chunk);
        
        // Update document's chunk count
        updateDocumentChunkCount(docId);
        
        // Audit
        audit("Deleted chunk", docId + " / " + section);
        
        log.info("Chunk {} deleted successfully", chunkId);
        
        return new DeleteResponse(
                "Chunk '" + section + "' deleted successfully",
                1,
                vectorsDeleted
        );
    }

    /**
     * Delete an entire document and all its chunks.
     */
    @Transactional
    public DeleteResponse deleteDocument(String docId) {
        log.info("Deleting document and all chunks: {}", docId);
        
        // Get all chunks for this document
        List<KbChunkRegistry> chunks = chunkRegistry.findByDocId(docId);
        
        if (chunks.isEmpty()) {
            // No chunks, but still clean up the persisted file and the document registry entry.
            docRegistry.findByDocId(docId).ifPresent(doc -> {
                deletePersistedFile(doc);
                docRegistry.delete(doc);
            });
            return new DeleteResponse("Document not found or already deleted", 0, 0);
        }
        
        // Batch delete vectors
        List<String> vectorIds = chunks.stream()
                .filter(c -> c.getVectorId() != null)
                .map(c -> c.getVectorId().toString())
                .toList();
        
        int vectorsDeleted = 0;
        if (!vectorIds.isEmpty()) {
            try {
                // Delete from the store the ACTIVE profile is serving from (per-profile table),
                // not the boot-wired default — otherwise deletes could miss the live vectors.
                modelResolver.activeVectorStore().delete(vectorIds);
                vectorsDeleted = vectorIds.size();
                log.debug("Batch deleted {} vectors", vectorsDeleted);
            } catch (Exception e) {
                log.warn("Could not batch delete vectors: {}", e.getMessage());
            }
        }
        
        // Delete all chunk registry entries
        chunkRegistry.deleteAll(chunks);
        log.debug("Deleted {} chunk registry entries", chunks.size());
        
        // Delete document registry entry AND its persisted source file from the KB folder.
        docRegistry.findByDocId(docId).ifPresent(doc -> {
            deletePersistedFile(doc);
            docRegistry.delete(doc);
            log.debug("Deleted document registry entry: {}", docId);
        });
        
        // Audit
        audit("Deleted document", docId + " (" + chunks.size() + " chunks)");
        
        log.info("Document {} and {} chunks deleted successfully", docId, chunks.size());
        
        return new DeleteResponse(
                "Document and " + chunks.size() + " chunk(s) deleted successfully",
                chunks.size(),
                vectorsDeleted
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HELPERS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Remove the document's persisted source file from the KB storage folder, if it has one.
     * CLIENT (uploaded) docs have a filePath; PRODUCT (classpath) docs do not. Missing files and
     * IO errors are ignored by the store, so this is safe to call unconditionally.
     */
    private void deletePersistedFile(co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbDocumentRegistry doc) {
        String filePath = doc.getFilePath();
        if (filePath == null || filePath.isBlank()) {
            return;
        }
        fileStore.delete(filePath);
        log.debug("Deleted persisted KB file: {}", filePath);
    }

    private void updateDocumentChunkCount(String docId) {
        docRegistry.findByDocId(docId).ifPresent(doc -> {
            int activeChunks = (int) chunkRegistry.findByDocId(docId).stream()
                    .filter(KbChunkRegistry::isActive)
                    .count();
            doc.setTotalChunks(activeChunks);
            docRegistry.save(doc);
            log.debug("Updated document {} chunk count to {}", docId, activeChunks);
        });
    }

    private ChunkSummaryDto toSummary(KbChunkRegistry chunk) {
        // Estimate content length from hash presence - actual content is in vector_store
        // We'll use a placeholder or fetch on demand
        return new ChunkSummaryDto(
                chunk.getId().toString(),
                chunk.getSection(),
                0, // Content length fetched separately when needed
                chunk.getContentHash(),
                fmt(chunk.getLastIngested()),
                chunk.isActive()
        );
    }

    private String fmt(LocalDateTime t) {
        return t == null ? "—" : t.format(FMT);
    }

    private String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    private void audit(String action, String detail) {
        auditRepo.save(AiConfigAudit.builder()
                .actor(currentUser())
                .action(action)
                .detail(detail)
                .build());
    }

    private String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "system";
    }
}
