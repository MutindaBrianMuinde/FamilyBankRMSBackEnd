package co.ke.emtechhousee.emtr.ai.adminconfig.ingestion;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit;
import co.ke.emtechhousee.emtr.ai.adminconfig.ingestion.IngestionPlanDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiConfigAuditRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbDocumentRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.model.ChunkDocument;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbDocumentRegistryRepository;
import co.ke.emtechhousee.emtr.ai.knowledgebase.service.MarkdownChunker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Bulk-upload ingestion with live, per-document progress (Section 10.7/10.8).
 *
 * <h3>Per-Document Batch Embedding Strategy</h3>
 * <p>Instead of embedding chunk-by-chunk (N HTTP calls per document), this service
 * batches all chunks of a single document into ONE {@code vectorStore.add()} call.
 * This reduces the embedding overhead while maintaining document-level progress
 * tracking and failure isolation.
 *
 * <h4>Flow per document:</h4>
 * <ol>
 *   <li><b>Batch delete</b> — ONE {@code vectorStore.delete(staleIds)} for all stale vectors</li>
 *   <li><b>Batch embed</b> — ONE {@code vectorStore.add(allChunks)} embeds all chunks together</li>
 *   <li><b>Batch persist</b> — ONE {@code registry.saveAll()} writes all registry rows</li>
 *   <li><b>Progress update</b> — ONE WebSocket publish after document completes</li>
 * </ol>
 *
 * <h4>Benefits:</h4>
 * <ul>
 *   <li>Reduced HTTP overhead: 1 call per doc instead of N calls per chunk</li>
 *   <li>Document-level failure isolation: if doc2 fails, doc1's vectors are already committed</li>
 *   <li>Better progress visibility: document completes as a unit</li>
 *   <li>pgvector batch INSERT: Spring AI batches all vectors into one INSERT statement</li>
 * </ul>
 *
 * <p>Progress is pushed via STOMP on {@code /topic/ai.ingestion.{jobId}}.
 */
@Service
@Slf4j
public class IngestionJobService {

    private final VectorStore vectorStore;
    private final KbChunkRegistryRepository registry;
    private final KbDocumentRegistryRepository docRegistry;
    private final AiProperties aiProperties;
    private final MarkdownChunker chunker;
    private final AiConfigAuditRepository auditRepo;
    private final ModelResolver modelResolver;
    private final SimpMessagingTemplate messagingTemplate;
    private final co.ke.emtechhousee.emtr.ai.knowledgebase.service.KbFileStore fileStore;
    private final co.ke.emtechhousee.emtr.ai.adminconfig.service.GeminiBatchEmbeddingService batchEmbeddingService;

    /** STOMP topic that carries the full live snapshot of a job to the admin UI. */
    static final String TOPIC_PREFIX = "/topic/ai.ingestion.";

    private final Map<String, IngestionJob> jobs = new ConcurrentHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "kb-ingestion-worker");
        t.setDaemon(true);
        return t;
    });

    private static final Set<String> TEXT_EXT = Set.of("md", "markdown", "txt");

    public IngestionJobService(VectorStore vectorStore, KbChunkRegistryRepository registry,
                               KbDocumentRegistryRepository docRegistry,
                               AiProperties aiProperties, MarkdownChunker chunker,
                               AiConfigAuditRepository auditRepo, ModelResolver modelResolver,
                               SimpMessagingTemplate messagingTemplate,
                               co.ke.emtechhousee.emtr.ai.knowledgebase.service.KbFileStore fileStore,
                               co.ke.emtechhousee.emtr.ai.adminconfig.service.GeminiBatchEmbeddingService batchEmbeddingService) {
        this.vectorStore = vectorStore;
        this.registry = registry;
        this.docRegistry = docRegistry;
        this.aiProperties = aiProperties;
        this.chunker = chunker;
        this.auditRepo = auditRepo;
        this.modelResolver = modelResolver;
        this.messagingTemplate = messagingTemplate;
        this.fileStore = fileStore;
        this.batchEmbeddingService = batchEmbeddingService;
    }

    private record UploadedFile(String name, byte[] bytes) {}

    /**
     * Reads the multipart files (request thread), creates the job, and schedules processing.
     *
     * <p>All UI uploads go to Client KB (source = CLIENT). Product KB documents come from
     * classpath ingestion, not this upload flow.
     */
    public IngestionJob startUpload(List<MultipartFile> files, List<String> docTypes, String actor) {
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    LEGACY INGESTION STARTED                              ║");
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
        log.info("→ Actor: {}", actor);
        log.info("→ Files: {}", files.size());
        
        modelResolver.ingestionVectorStore();

        String source = "CLIENT";
        String fallbackDocType = "user_guide";
        List<UploadedFile> uploaded = new ArrayList<>();
        List<DocIngestProgress> progress = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            MultipartFile f = files.get(i);
            String name = f.getOriginalFilename() == null ? "unnamed" : f.getOriginalFilename();
            String docType = (docTypes != null && i < docTypes.size()) ? normalizeDocType(docTypes.get(i)) : fallbackDocType;
            try {
                uploaded.add(new UploadedFile(name, f.getBytes()));
                log.debug("  → Read file: {} ({} bytes)", name, f.getSize());
            } catch (Exception e) {
                uploaded.add(new UploadedFile(name, new byte[0]));
                log.error("  → Failed to read file: {} - {}", name, e.getMessage());
            }
            progress.add(new DocIngestProgress(name, source, docType));
        }

        String jobId = UUID.randomUUID().toString();
        log.info("→ Generated jobId: {}", jobId);
        
        IngestionJob job = new IngestionJob(jobId, source, progress);
        jobs.put(jobId, job);

        publish(job);
        worker.submit(() -> process(job, uploaded, actor));
        return job;
    }

    private String normalizeDocType(String docType) {
        if (docType == null || docType.isBlank()) return "user_guide";
        String normalized = docType.trim().toLowerCase().replace("-", "_");
        return Set.of("user_guide", "technical").contains(normalized) ? normalized : "user_guide";
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PLAN-BASED EXECUTION (new flow)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Executes an ingestion plan - only embeds what's actually needed.
     * Uses per-document batch embedding for efficiency.
     */
    public IngestionJob executeFromPlan(StoredPlan plan, String actor) {
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    PLAN-BASED INGESTION STARTED                          ║");
        log.info("║                    (Per-Document Batch Embedding)                        ║");
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
        log.info("→ Plan ID: {}", plan.getPlanId());
        log.info("→ Actor: {}", actor);
        log.info("→ Documents in plan: {}", plan.getDocuments().size());
        
        modelResolver.ingestionVectorStore();
        log.debug("→ Embedding model validated");

        String source = "CLIENT";
        List<DocIngestProgress> progress = plan.getDocuments().stream()
                .filter(d -> d.getStatus() != DocumentStatus.UNCHANGED && d.getStatus() != DocumentStatus.PARSE_ERROR)
                .map(d -> new DocIngestProgress(d.getFileName(), source, d.getDocType()))
                .toList();

        if (progress.isEmpty()) {
            log.info("→ All documents were unchanged or had errors - nothing to process");
            String jobId = UUID.randomUUID().toString();
            IngestionJob job = new IngestionJob(jobId, source, new ArrayList<>());
            job.setStatus("COMPLETED");
            jobs.put(jobId, job);
            
            auditRepo.save(AiConfigAudit.builder()
                    .actor(actor)
                    .action("Ingestion skipped")
                    .detail("All documents were unchanged or had errors")
                    .build());
            return job;
        }

        log.info("→ Documents to process: {} (excluding unchanged/error)", progress.size());

        String jobId = UUID.randomUUID().toString();
        log.info("→ Generated jobId: {}", jobId);
        
        IngestionJob job = new IngestionJob(jobId, source, new ArrayList<>(progress));
        jobs.put(jobId, job);

        publish(job);
        worker.submit(() -> processFromPlan(job, plan, actor));
        return job;
    }

    /**
     * Processes documents from a pre-computed plan using per-document batch embedding.
     *
     * <p>For each document:
     * <ol>
     *   <li>Batch delete all stale/removed vectors in ONE call</li>
     *   <li>Batch embed all new/changed chunks in ONE vectorStore.add() call</li>
     *   <li>Batch save all registry entries in ONE saveAll() call</li>
     * </ol>
     */
    private void processFromPlan(IngestionJob job, StoredPlan plan, String actor) {
        log.info("┌─────────────────────────────────────────────────────────────────────────┐");
        log.info("│ PROCESSING PLAN-BASED INGESTION (Per-Document Batching)                │");
        log.info("└─────────────────────────────────────────────────────────────────────────┘");

        int failures = 0;
        // Resolve embedding model from database config, not application.yml
        var resolvedEmbeddingConfig = modelResolver.defaultEmbeddingConfig()
                .orElseThrow(() -> new IllegalStateException("No default embedding model configured"));
        String embeddingModel = resolvedEmbeddingConfig.getName();
        int embeddingDim = resolvedEmbeddingConfig.getDimension() != null
                ? resolvedEmbeddingConfig.getDimension()
                : aiProperties.getEmbedding().getDimension();
        // Use the resolved vector store from database config
        VectorStore resolvedVectorStore = modelResolver.ingestionVectorStore();
        LocalDateTime now = LocalDateTime.now();
        

        log.debug("→ Embedding model: {}", embeddingModel);
        log.debug("→ Embedding dimension: {}", embeddingDim);

        // ═══════════════════════════════════════════════════════════════════════════
        // BATCH API CHECK: If enabled, submit all chunks corpus-wide in ONE batch job
        // ═══════════════════════════════════════════════════════════════════════════
        var embeddingConfig = modelResolver.defaultEmbeddingConfig().orElse(null);
        if (embeddingConfig != null && 
            embeddingConfig.getProvider() == co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider.GOOGLE &&
            Boolean.TRUE.equals(embeddingConfig.getUseBatchApi())) {
            
            log.info("╔══════════════════════════════════════════════════════════════════════════╗");
            log.info("║     BATCH API ENABLED - Submitting corpus-wide batch job                ║");
            log.info("╚══════════════════════════════════════════════════════════════════════════╝");
            
            processWithBatchApi(job, plan, embeddingConfig, actor, now);
            return;  // Embedding completes async; poll triggers vector persistence
        }

        int docIndex = 0;
        for (StoredDocumentPlan docPlan : plan.getDocuments()) {
            // Skip unchanged and error documents
            if (docPlan.getStatus() == DocumentStatus.UNCHANGED || 
                docPlan.getStatus() == DocumentStatus.PARSE_ERROR) {
                log.debug("→ Skipping document: {} (status: {})", docPlan.getFileName(), docPlan.getStatus());
                continue;
            }

            DocIngestProgress dp = job.getDocuments().get(docIndex++);
            dp.setDocId(docPlan.getDocId());

            log.info("┌─────────────────────────────────────────────────────────────────────────┐");
            log.info("│ Processing: {} ({})", docPlan.getFileName(), docPlan.getDocId());
            log.info("│ Status: {}, DocType: {}", docPlan.getStatus(), docPlan.getDocType());
            log.info("└─────────────────────────────────────────────────────────────────────────┘");

            try {
                dp.setStatus("PROCESSING");
                publish(job);

                // Classify chunks by action
                List<StoredChunkPlan> toEmbed = docPlan.getChunks().stream()
                        .filter(c -> c.getAction() == ChunkAction.NEW_EMBED || c.getAction() == ChunkAction.RE_EMBED)
                        .toList();
                List<StoredChunkPlan> toRemove = docPlan.getChunks().stream()
                        .filter(c -> c.getAction() == ChunkAction.REMOVE)
                        .toList();
                List<StoredChunkPlan> toSkip = docPlan.getChunks().stream()
                        .filter(c -> c.getAction() == ChunkAction.SKIP)
                        .toList();
                
                // Collect RE_EMBED chunks that need old vectors deleted
                List<StoredChunkPlan> toReEmbed = docPlan.getChunks().stream()
                        .filter(c -> c.getAction() == ChunkAction.RE_EMBED)
                        .toList();

                log.info("  → Chunks: {} to embed ({} new, {} re-embed), {} to skip, {} to remove", 
                        toEmbed.size(), toEmbed.size() - toReEmbed.size(), toReEmbed.size(),
                        toSkip.size(), toRemove.size());

                dp.setChunksTotal(toEmbed.size());
                dp.setStatus("EMBEDDING");
                publish(job);

                // ═══════════════════════════════════════════════════════════════════
                // STEP 1: Batch delete all stale vectors (REMOVE + RE_EMBED old vectors)
                // ═══════════════════════════════════════════════════════════════════
                List<String> vectorIdsToDelete = new ArrayList<>();
                
                // Collect REMOVE vectors
                for (StoredChunkPlan chunk : toRemove) {
                    if (chunk.getExistingVectorId() != null) {
                        vectorIdsToDelete.add(chunk.getExistingVectorId());
                    }
                }
                
                // Collect RE_EMBED old vectors
                for (StoredChunkPlan chunk : toReEmbed) {
                    if (chunk.getExistingVectorId() != null) {
                        vectorIdsToDelete.add(chunk.getExistingVectorId());
                    }
                }

                if (!vectorIdsToDelete.isEmpty()) {
                    log.debug("  → Batch deleting {} stale vector(s)...", vectorIdsToDelete.size());
                    long deleteStart = System.currentTimeMillis();
                    try {
                        vectorStore.delete(vectorIdsToDelete);
                        log.debug("  ✓ Deleted {} vector(s) in {}ms", 
                                vectorIdsToDelete.size(), System.currentTimeMillis() - deleteStart);
                    } catch (Exception e) {
                        log.warn("  → Could not delete stale vectors: {}", e.getMessage());
                    }
                }

                // ═══════════════════════════════════════════════════════════════════
                // STEP 2: Batch embed all chunks for this document in ONE call
                // ═══════════════════════════════════════════════════════════════════
                List<KbChunkRegistry> newRegistryRows = new ArrayList<>();
                
                if (!toEmbed.isEmpty()) {
                    log.debug("  → Batch embedding {} chunk(s) in ONE vectorStore.add() call...", toEmbed.size());
                    
                    // Build all Document objects with pre-generated vector IDs
                    List<Document> documentsToEmbed = new ArrayList<>();
                    Map<String, StoredChunkPlan> vectorIdToChunk = new HashMap<>();
                    
                    for (StoredChunkPlan chunk : toEmbed) {
                        String vectorId = UUID.randomUUID().toString();
                        
                        Map<String, Object> metadata = new HashMap<>();
                        metadata.put("doc_id", docPlan.getDocId());
                        metadata.put("section", chunk.getSection());
                        metadata.put("source", "client");
                        metadata.put("doc_type", docPlan.getDocType());
                        
                        documentsToEmbed.add(new Document(vectorId, chunk.getEmbedContent(), metadata));
                        vectorIdToChunk.put(vectorId, chunk);
                        
                        // Pre-build registry row (vectorId is known)
                        newRegistryRows.add(KbChunkRegistry.builder()
                                .docId(docPlan.getDocId())
                                .section(chunk.getSection())
                                .contentHash(chunk.getContentHash())
                                .vectorId(UUID.fromString(vectorId))
                                .lastIngested(now)
                                .embeddingModel(embeddingModel)
                                .embeddingDim(embeddingDim)
                                .active(true)
                                .build());
                    }
                    
                    // ONE embedding call for all chunks of this document
                    long embedStart = System.currentTimeMillis();
                    vectorStore.add(documentsToEmbed);
                    long embedTime = System.currentTimeMillis() - embedStart;
                    
                    log.info("  ✓ Batch embedded {} chunk(s) in {}ms (avg {}ms/chunk)", 
                            toEmbed.size(), embedTime, 
                            toEmbed.isEmpty() ? 0 : embedTime / toEmbed.size());
                    
                    // Update progress - all chunks done at once
                    dp.setChunksDone(toEmbed.size());
                    publish(job);
                }

                // ═══════════════════════════════════════════════════════════════════
                // STEP 3: Handle registry updates for REMOVE and RE_EMBED
                // ═══════════════════════════════════════════════════════════════════
                List<KbChunkRegistry> registryRowsToSave = new ArrayList<>(newRegistryRows);
                
                // Deactivate REMOVE chunks in registry
                for (StoredChunkPlan chunk : toRemove) {
                    registry.findByDocIdAndSection(docPlan.getDocId(), chunk.getSection())
                            .ifPresent(existing -> {
                                existing.setActive(false);
                                existing.setVectorId(null);
                                registryRowsToSave.add(existing);
                            });
                }
                
                // Delete old RE_EMBED registry entries (they'll be replaced by newRegistryRows)
                for (StoredChunkPlan chunk : toReEmbed) {
                    registry.findByDocIdAndSection(docPlan.getDocId(), chunk.getSection())
                            .ifPresent(registry::delete);
                }

                // ═══════════════════════════════════════════════════════════════════
                // STEP 4: Batch save all registry rows for this document
                // ═══════════════════════════════════════════════════════════════════
                if (!registryRowsToSave.isEmpty()) {
                    registry.saveAll(registryRowsToSave);
                    log.debug("  ✓ Saved {} registry row(s) in ONE saveAll()", registryRowsToSave.size());
                }

                // ═══════════════════════════════════════════════════════════════════
                // STEP 5: Update document registry
                // ═══════════════════════════════════════════════════════════════════
                int totalActiveChunks = toEmbed.size() + toSkip.size();

                // Persist the raw source file so the corpus can be re-ingested later without
                // user re-upload (e.g. on a chunking or embedding-model change).
                String storedPath = null;
                if (docPlan.getFileContent() != null) {
                    try {
                        storedPath = fileStore.write(relativePathFor(docPlan.getDocId(), docPlan.getFileName()),
                                docPlan.getFileContent().getBytes(StandardCharsets.UTF_8));
                    } catch (Exception e) {
                        log.warn("  → Could not persist source file for {}: {}", docPlan.getDocId(), e.getMessage());
                    }
                }
                final String storedPathFinal = storedPath;

                docRegistry.findByDocId(docPlan.getDocId()).ifPresentOrElse(
                        existing -> {
                            existing.setLastIngestedAt(now);
                            existing.setTotalChunks(totalActiveChunks);
                            existing.setFileHash(docPlan.getFileHash());
                            existing.setStatus("ACTIVE");
                            if (storedPathFinal != null) existing.setFilePath(storedPathFinal);
                            docRegistry.save(existing);
                            log.debug("  ✓ Updated document registry entry");
                        },
                        () -> {
                            docRegistry.save(KbDocumentRegistry.builder()
                                    .docId(docPlan.getDocId())
                                    .fileName(docPlan.getFileName())
                                    .filePath(storedPathFinal)
                                    .docType(docPlan.getDocType())
                                    .source("CLIENT")
                                    .uploadedBy(actor)
                                    .uploadedAt(now)
                                    .lastIngestedAt(now)
                                    .totalChunks(totalActiveChunks)
                                    .fileHash(docPlan.getFileHash())
                                    .status("ACTIVE")
                                    .build());
                            log.debug("  ✓ Created new document registry entry");
                        }
                );

                dp.setStatus("COMMITTED");
                dp.setMessage(toEmbed.size() + " embedded, " + toSkip.size() + " skipped, " + toRemove.size() + " removed");
                publish(job);
                
                log.info("  ✓ COMMITTED: {} embedded, {} skipped, {} removed", 
                        toEmbed.size(), toSkip.size(), toRemove.size());

            } catch (Exception e) {
                log.error("  ✗ FAILED: {} - {}", docPlan.getFileName(), e.getMessage(), e);
                dp.setStatus("FAILED");
                dp.setMessage(e.getMessage() == null ? "Embedding failed" : e.getMessage());
                failures++;
                publish(job);
            }
        }

        job.setStatus(failures == 0 ? "COMPLETED" : (failures == job.getDocuments().size() ? "FAILED" : "COMPLETED_WITH_ERRORS"));
        publish(job);

        // Audit
        int committed = (int) job.getDocuments().stream().filter(d -> "COMMITTED".equals(d.getStatus())).count();
        int totalChunksEmbedded = job.getDocuments().stream()
                .filter(d -> "COMMITTED".equals(d.getStatus()))
                .mapToInt(DocIngestProgress::getChunksDone)
                .sum();
        
        auditRepo.save(AiConfigAudit.builder()
                .actor(actor)
                .action("Plan-based ingestion (batch)")
                .detail(committed + "/" + job.getDocuments().size() + " file(s), " + 
                        totalChunksEmbedded + " chunk(s) embedded")
                .build());
        
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    PLAN-BASED INGESTION COMPLETE                         ║");
        log.info("╠══════════════════════════════════════════════════════════════════════════╣");
        log.info("║ Result: {} ({}/{} docs, {} chunks embedded)                              ",
                job.getStatus(), committed, job.getDocuments().size(), totalChunksEmbedded);
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
    }

    /** Broadcasts the full live job snapshot to subscribers. */
    private void publish(IngestionJob job) {
        try {
            messagingTemplate.convertAndSend(TOPIC_PREFIX + job.getJobId(), job);
            log.trace("→ Published job progress: {} (status: {})", job.getJobId(), job.getStatus());
        } catch (Exception e) {
            log.warn("Could not push ingestion progress for job {}: {}", job.getJobId(), e.getMessage());
        }
    }

    public IngestionJob getJob(String jobId) {
        return jobs.get(jobId);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // GEMINI BATCH API PATH (corpus-wide async embedding)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Processes ingestion via Gemini Batch API: collects ALL chunks across ALL documents and
     * submits them in ONE batch job. Embedding completes asynchronously; the scheduled poller
     * detects SUCCEEDED and triggers vector persistence + registry updates.
     */
    private void processWithBatchApi(IngestionJob job, StoredPlan plan, 
                                     co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig embeddingConfig,
                                     String actor, LocalDateTime now) {
        try {
            String embeddingModel = embeddingConfig.getName();
            int embeddingDim = embeddingConfig.getDimension() != null ? embeddingConfig.getDimension() : 768;

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 1: Collect ALL chunks that need embedding across ALL documents
            // ═══════════════════════════════════════════════════════════════════════
            List<BatchChunkInfo> allChunks = new ArrayList<>();
            int chunkIndex = 0;

            for (StoredDocumentPlan docPlan : plan.getDocuments()) {
                if (docPlan.getStatus() == DocumentStatus.UNCHANGED ||
                    docPlan.getStatus() == DocumentStatus.PARSE_ERROR) {
                    continue;
                }

                for (StoredChunkPlan chunk : docPlan.getChunks()) {
                    if (chunk.getAction() == ChunkAction.NEW_EMBED || chunk.getAction() == ChunkAction.RE_EMBED) {
                        String key = "chunk-" + chunkIndex++;
                        String vectorId = UUID.randomUUID().toString();
                        
                        allChunks.add(new BatchChunkInfo(
                                key,
                                vectorId,
                                docPlan.getDocId(),
                                docPlan.getDocType(),
                                chunk.getSection(),
                                chunk.getContentHash(),
                                chunk.getEmbedContent()
                        ));
                    }
                }
            }

            if (allChunks.isEmpty()) {
                log.info("→ No chunks to embed, completing immediately");
                job.setStatus("COMPLETED");
                publish(job);
                return;
            }

            log.info("→ Collected {} total chunk(s) for batch embedding", allChunks.size());

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 2: Build the durable chunk mapping JSON
            // ═══════════════════════════════════════════════════════════════════════
            var objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            var mappingNode = objectMapper.createObjectNode();
            
            for (BatchChunkInfo info : allChunks) {
                var chunkNode = objectMapper.createObjectNode();
                chunkNode.put("docId", info.docId());
                chunkNode.put("vectorId", info.vectorId());
                chunkNode.put("section", info.section());
                chunkNode.put("contentHash", info.contentHash());
                chunkNode.put("docType", info.docType());
                // Carry the chunk text through durably so it can be persisted to the
                // vector store's content column when the batch embeddings return.
                // The embedding alone cannot reconstruct the text; RAG needs the text
                // to feed the LLM as context.
                chunkNode.put("content", info.content());
                mappingNode.set(info.key(), chunkNode);
            }
            String chunkMappingJson = objectMapper.writeValueAsString(mappingNode);

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 3: Build batch request payload
            // ═══════════════════════════════════════════════════════════════════════
            var requestsArray = objectMapper.createArrayNode();
            for (BatchChunkInfo info : allChunks) {
                var request = objectMapper.createObjectNode();
                request.put("key", info.key());
                
                var requestBody = objectMapper.createObjectNode();
                var content = objectMapper.createObjectNode();
                var parts = objectMapper.createArrayNode();
                var textPart = objectMapper.createObjectNode();
                textPart.put("text", info.content());
                parts.add(textPart);
                content.set("parts", parts);
                requestBody.set("content", content);
                
                if (embeddingDim != 3072) {
                    requestBody.put("output_dimensionality", embeddingDim);
                }
                
                request.set("request", requestBody);
                requestsArray.add(request);
            }
            String requestPayload = objectMapper.writeValueAsString(requestsArray);

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 4: Create and save batch job with durable context
            // ═══════════════════════════════════════════════════════════════════════
            var batchJob = co.ke.emtechhousee.emtr.ai.adminconfig.entity.GeminiBatchJob.builder()
                    .ingestionJobId(job.getJobId())
                    .docId(null)  // Corpus-wide, not per-doc
                    .status(co.ke.emtechhousee.emtr.ai.adminconfig.entity.GeminiBatchJobStatus.PENDING)
                    .totalRequests(allChunks.size())
                    .embeddingModel(embeddingModel)
                    .embeddingDimension(embeddingDim)
                    .modelConfigId(embeddingConfig.getId())
                    .requestPayload(requestPayload)
                    .chunkMappingJson(chunkMappingJson)
                    .createdBy(actor)
                    .build();

            // Submit to batch service (saves job + calls Google API)
            batchJob = batchEmbeddingService.submitBatchJob(batchJob, embeddingConfig);

            log.info("→ Batch job submitted: {} ({} chunks)", batchJob.getId(), allChunks.size());
            log.info("→ Google batch name: {}", batchJob.getGoogleBatchName());

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 5: Update ingestion job status based on batch completion
            // ═══════════════════════════════════════════════════════════════════════
            // batchEmbedContents is synchronous, so batch may already be SUCCEEDED
            if (batchJob.getStatus() == co.ke.emtechhousee.emtr.ai.adminconfig.entity.GeminiBatchJobStatus.SUCCEEDED) {
                // Batch completed synchronously - mark ingestion as complete
                job.setStatus("COMPLETED");
                for (DocIngestProgress dp : job.getDocuments()) {
                    dp.setStatus("INDEXED");
                    dp.setMessage("Embedded via Gemini batch API");
                }
                log.info("╔══════════════════════════════════════════════════════════════════════════╗");
                log.info("║     BATCH EMBEDDING COMPLETED (synchronous)                             ║");
                log.info("║     Job ID: {}                             ", batchJob.getId());
                log.info("║     Chunks: {} embedded and indexed                                     ", allChunks.size());
                log.info("╚══════════════════════════════════════════════════════════════════════════╝");
            } else {
                // Batch still pending (async Batch API path, if ever used)
                job.setStatus("PENDING_BATCH");
                for (DocIngestProgress dp : job.getDocuments()) {
                    dp.setStatus("PENDING_BATCH");
                    dp.setMessage("Awaiting Gemini Batch API completion");
                }
                log.info("╔══════════════════════════════════════════════════════════════════════════╗");
                log.info("║     BATCH JOB SUBMITTED - Embeddings will complete asynchronously       ║");
                log.info("║     Job ID: {}                             ", batchJob.getId());
                log.info("║     Chunks: {}                                                          ", allChunks.size());
                log.info("╚══════════════════════════════════════════════════════════════════════════╝");
            }
            publish(job);

            // Audit
            auditRepo.save(co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit.builder()
                    .actor(actor)
                    .action("Batch API ingestion " + (batchJob.getStatus() == co.ke.emtechhousee.emtr.ai.adminconfig.entity.GeminiBatchJobStatus.SUCCEEDED ? "completed" : "submitted"))
                    .detail(allChunks.size() + " chunk(s) processed via Gemini Batch API, job: " + batchJob.getId())
                    .build());

        } catch (Exception e) {
            log.error("Failed to submit batch job: {}", e.getMessage(), e);
            job.setStatus("FAILED");
            for (DocIngestProgress dp : job.getDocuments()) {
                dp.setStatus("FAILED");
                dp.setMessage("Batch submission failed: " + e.getMessage());
            }
            publish(job);
        }
    }

    /** Info about a chunk being submitted to batch API. */
    private record BatchChunkInfo(
            String key,
            String vectorId,
            String docId,
            String docType,
            String section,
            String contentHash,
            String content
    ) {}

    // ══════════════════════════════════════════════════════════════════════════
    // PARAMETERIZED RE-INGEST (for migration engine)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Re-ingests a single document into an explicit target VectorStore.
     *
     * <p>Used by the migration engine to re-embed documents when switching to a different
     * embedding model/dimension. Reads the persisted source file, re-chunks, and embeds
     * into the provided targetStore — independent of the autowired singleton.
     *
     * @param docId           the document ID to re-ingest
     * @param targetStore     the VectorStore to embed into (e.g., a new table for the new dimension)
     * @param embeddingModel  the name of the embedding model being used (for registry metadata)
     * @param embeddingDim    the dimension of the embedding vectors (for registry metadata)
     * @return the number of chunks successfully embedded, or -1 if the document couldn't be processed
     */
    public int reIngestDocument(String docId, VectorStore targetStore, String embeddingModel, int embeddingDim) {
        log.info("  → Re-ingesting document: {} (model={}, dim={})", docId, embeddingModel, embeddingDim);

        // Load document registry to get file metadata
        var docOpt = docRegistry.findByDocId(docId);
        if (docOpt.isEmpty()) {
            log.warn("    → Document not found in registry: {}", docId);
            return -1;
        }
        var doc = docOpt.get();

        // Read persisted source file
        if (doc.getFilePath() == null || doc.getFilePath().isBlank()) {
            log.warn("    → No persisted file path for document: {}", docId);
            return -1;
        }
        String content;
        try {
            content = fileStore.readString(doc.getFilePath());
        } catch (Exception e) {
            log.warn("    → Could not read persisted file for {}: {}", docId, e.getMessage());
            return -1;
        }

        // Chunk the content
        List<ChunkDocument> chunks = chunker.chunk(content, docId + ".md");
        if (chunks.isEmpty()) {
            chunks = fallbackSplit(content, docId, doc.getSource(), doc.getDocType());
        }
        if (chunks.isEmpty()) {
            log.warn("    → No content to embed for: {}", docId);
            return 0;
        }

        // Delete old chunk registry entries for this document (migration creates fresh entries)
        registry.deleteByDocId(docId);

        // Build Document objects for embedding
        List<Document> documentsToEmbed = new ArrayList<>();
        List<KbChunkRegistry> registryRows = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (ChunkDocument chunk : chunks) {
            String vectorId = UUID.randomUUID().toString();

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("doc_id", docId);
            metadata.put("section", chunk.getSection());
            metadata.put("source", doc.getSource().toLowerCase());
            metadata.put("doc_type", doc.getDocType());

            documentsToEmbed.add(new Document(vectorId, chunk.getEmbedContent(), metadata));

            registryRows.add(KbChunkRegistry.builder()
                    .docId(docId)
                    .section(chunk.getSection())
                    .contentHash(sha256(chunk.getRawContent()))
                    .vectorId(UUID.fromString(vectorId))
                    .lastIngested(now)
                    .embeddingModel(embeddingModel)
                    .embeddingDim(embeddingDim)
                    .active(true)
                    .build());
        }

        // Batch embed into the TARGET store
        long embedStart = System.currentTimeMillis();
        targetStore.add(documentsToEmbed);
        long embedTime = System.currentTimeMillis() - embedStart;

        log.info("    ✓ Embedded {} chunk(s) into target store in {}ms", chunks.size(), embedTime);

        // Save registry rows (they'll have the new embeddingModel/embeddingDim)
        registry.saveAll(registryRows);

        return chunks.size();
    }

    /**
     * Batch re-ingests all documents with persisted files into a target VectorStore.
     *
     * <p>Used by the migration engine to rebuild the entire corpus for a new embedding model.
     * Returns a summary of what was processed.
     *
     * @param targetStore     the VectorStore to embed into
     * @param embeddingModel  the name of the embedding model
     * @param embeddingDim    the dimension of the embeddings
     * @return a map with keys: "total", "success", "failed", "chunks"
     */
    @Transactional
    public Map<String, Integer> reIngestAll(VectorStore targetStore, String embeddingModel, int embeddingDim) {
        return reIngestAll(targetStore, embeddingModel, embeddingDim, null);
    }

    /**
     * Progress update during re-ingestion. Passed to the caller's callback on each document completion.
     */
    public record ReIngestProgress(int docsTotal, int docsProcessed, int docsFailed, int chunksEmbedded, String currentDocId) {}

    /**
     * Batch re-ingests all documents with persisted files into a target VectorStore.
     * Publishes progress via the provided callback after each document.
     *
     * @param targetStore       the VectorStore to embed into
     * @param embeddingModel    the name of the embedding model
     * @param embeddingDim      the dimension of the embeddings
     * @param progressCallback  optional callback invoked after each document with current progress
     * @return a map with keys: "total", "success", "failed", "chunks"
     */
    @Transactional
    public Map<String, Integer> reIngestAll(VectorStore targetStore, String embeddingModel, int embeddingDim,
                                            Consumer<ReIngestProgress> progressCallback) {
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    BULK RE-INGEST STARTED                                ║");
        log.info("╠══════════════════════════════════════════════════════════════════════════╣");
        log.info("║ Target model: {}, dimension: {}                                          ", embeddingModel, embeddingDim);
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");

        List<KbDocumentRegistry> docs = docRegistry.findAll().stream()
                .filter(d -> "ACTIVE".equals(d.getStatus()) && d.getFilePath() != null && !d.getFilePath().isBlank())
                .toList();

        int total = docs.size();
        int success = 0;
        int failed = 0;
        int totalChunks = 0;

        log.info("→ Found {} document(s) with persisted files", total);

        // Publish initial progress (0 processed)
        if (progressCallback != null) {
            progressCallback.accept(new ReIngestProgress(total, 0, 0, 0, null));
        }

        for (KbDocumentRegistry doc : docs) {
            int chunks = reIngestDocument(doc.getDocId(), targetStore, embeddingModel, embeddingDim);
            if (chunks >= 0) {
                success++;
                totalChunks += chunks;
            } else {
                failed++;
            }

            // Publish progress after each document
            if (progressCallback != null) {
                progressCallback.accept(new ReIngestProgress(total, success + failed, failed, totalChunks, doc.getDocId()));
            }
        }

        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    BULK RE-INGEST COMPLETE                               ║");
        log.info("╠══════════════════════════════════════════════════════════════════════════╣");
        log.info("║ Result: {}/{} docs, {} chunks embedded                                   ", success, total, totalChunks);
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");

        return Map.of("total", total, "success", success, "failed", failed, "chunks", totalChunks);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // LEGACY FLOW (no plan) — also updated to use per-document batching
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Legacy processing without a plan. Also uses per-document batch embedding.
     */
    private void process(IngestionJob job, List<UploadedFile> files, String actor) {
        log.info("┌─────────────────────────────────────────────────────────────────────────┐");
        log.info("│ PROCESSING LEGACY INGESTION (Per-Document Batching)                    │");
        log.info("└─────────────────────────────────────────────────────────────────────────┘");
        
        int failures = 0;
        String embeddingModel = aiProperties.getEmbedding().getModel();
        int embeddingDim = aiProperties.getEmbedding().getDimension();

        for (int i = 0; i < files.size(); i++) {
            UploadedFile file = files.get(i);
            DocIngestProgress dp = job.getDocuments().get(i);
            String source = dp.getSource();
            String docType = dp.getDocType();
            
            log.info("┌─────────────────────────────────────────────────────────────────────────┐");
            log.info("│ Processing: {} [{}/{}]", file.name(), i + 1, files.size());
            log.info("└─────────────────────────────────────────────────────────────────────────┘");
            
            try {
                dp.setStatus("PARSING");
                publish(job);
                
                String ext = extension(file.name());
                if (!TEXT_EXT.contains(ext)) {
                    log.warn("  → Unsupported file type: .{}", ext);
                    dp.setStatus("UNSUPPORTED");
                    dp.setMessage("Only .md, .markdown and .txt are supported in this phase");
                    failures++;
                    publish(job);
                    continue;
                }

                String content = new String(file.bytes(), StandardCharsets.UTF_8);
                String baseName = stripExtension(file.name());
                String docId = "CLIENT".equals(source) ? "client/" + slug(baseName) : slug(baseName);
                dp.setDocId(docId);
                log.debug("  → DocId: {}", docId);

                List<ChunkDocument> chunks = chunker.chunk(content, docId + ".md");
                if (chunks.isEmpty()) {
                    log.debug("  → No markdown sections, using fallback split");
                    chunks = fallbackSplit(content, docId, source, docType);
                }
                if (chunks.isEmpty()) {
                    log.warn("  → No content to ingest");
                    dp.setStatus("FAILED");
                    dp.setMessage("No content to ingest");
                    failures++;
                    publish(job);
                    continue;
                }
                log.debug("  → Parsed into {} chunk(s)", chunks.size());

                // Override doc_type and source in chunk metadata
                for (ChunkDocument chunk : chunks) {
                    chunk.getMetadata().put("doc_type", docType);
                    chunk.getMetadata().put("source", source.toLowerCase());
                }

                dp.setChunksTotal(chunks.size());
                dp.setStatus("EMBEDDING");
                publish(job);

                // ═══════════════════════════════════════════════════════════════════
                // STEP 1: Batch delete existing vectors for this document
                // ═══════════════════════════════════════════════════════════════════
                log.debug("  → Deactivating existing chunks for docId: {}", docId);
                deactivateExisting(docId);

                // ═══════════════════════════════════════════════════════════════════
                // STEP 2: Batch embed all chunks in ONE vectorStore.add() call
                // ═══════════════════════════════════════════════════════════════════
                log.debug("  → Batch embedding {} chunk(s) in ONE call...", chunks.size());
                
                List<Document> documentsToEmbed = new ArrayList<>();
                List<KbChunkRegistry> registryRows = new ArrayList<>();
                LocalDateTime now = LocalDateTime.now();
                
                for (ChunkDocument chunk : chunks) {
                    String vectorId = UUID.randomUUID().toString();
                    
                    documentsToEmbed.add(new Document(vectorId, chunk.getEmbedContent(), chunk.getMetadata()));
                    
                    registryRows.add(KbChunkRegistry.builder()
                            .docId(chunk.getDocId())
                            .section(chunk.getSection())
                            .contentHash(sha256(chunk.getRawContent()))
                            .vectorId(UUID.fromString(vectorId))
                            .lastIngested(now)
                            .embeddingModel(embeddingModel)
                            .embeddingDim(embeddingDim)
                            .active(true)
                            .build());
                }
                
                // ONE embedding call for all chunks
                long embedStart = System.currentTimeMillis();
                vectorStore.add(documentsToEmbed);
                long embedTime = System.currentTimeMillis() - embedStart;
                
                log.info("  ✓ Batch embedded {} chunk(s) in {}ms (avg {}ms/chunk)", 
                        chunks.size(), embedTime, 
                        chunks.isEmpty() ? 0 : embedTime / chunks.size());
                
                // Update progress - all chunks done
                dp.setChunksDone(chunks.size());
                publish(job);

                // ═══════════════════════════════════════════════════════════════════
                // STEP 3: Batch save all registry rows
                // ═══════════════════════════════════════════════════════════════════
                registry.saveAll(registryRows);
                log.debug("  ✓ Saved {} registry row(s)", registryRows.size());

                // Persist the raw source file + document registry so it can be re-ingested later.
                String legacyStoredPath = null;
                try {
                    legacyStoredPath = fileStore.write(relativePathFor(docId, file.name()), file.bytes());
                } catch (Exception e) {
                    log.warn("  → Could not persist source file for {}: {}", docId, e.getMessage());
                }
                final String legacyStoredPathFinal = legacyStoredPath;
                final String fileHash = sha256(content);
                docRegistry.findByDocId(docId).ifPresentOrElse(
                        existing -> {
                            existing.setLastIngestedAt(now);
                            existing.setTotalChunks(registryRows.size());
                            existing.setFileHash(fileHash);
                            existing.setStatus("ACTIVE");
                            if (legacyStoredPathFinal != null) existing.setFilePath(legacyStoredPathFinal);
                            docRegistry.save(existing);
                        },
                        () -> docRegistry.save(KbDocumentRegistry.builder()
                                .docId(docId)
                                .fileName(file.name())
                                .filePath(legacyStoredPathFinal)
                                .docType(docType)
                                .source(source)
                                .uploadedBy(actor)
                                .uploadedAt(now)
                                .lastIngestedAt(now)
                                .totalChunks(registryRows.size())
                                .fileHash(fileHash)
                                .status("ACTIVE")
                                .build())
                );
                
                dp.setStatus("COMMITTED");
                dp.setMessage(registryRows.size() + " chunk(s) embedded");
                publish(job);
                
                log.info("  ✓ COMMITTED: {} chunk(s) embedded", registryRows.size());
                
            } catch (Exception e) {
                log.error("  ✗ FAILED: {} - {}", file.name(), e.getMessage(), e);
                dp.setStatus("FAILED");
                dp.setMessage(e.getMessage() == null ? "Embedding failed" : e.getMessage());
                failures++;
                publish(job);
            }
        }

        job.setStatus(failures == 0 ? "COMPLETED" : (failures == files.size() ? "FAILED" : "COMPLETED_WITH_ERRORS"));
        publish(job);

        int committed = (int) job.getDocuments().stream().filter(d -> "COMMITTED".equals(d.getStatus())).count();
        int totalChunks = job.getDocuments().stream()
                .filter(d -> "COMMITTED".equals(d.getStatus()))
                .mapToInt(DocIngestProgress::getChunksDone)
                .sum();
        
        String corpora = job.getDocuments().stream().map(DocIngestProgress::getSource).distinct().sorted()
                .reduce((a, b) -> a + "+" + b).orElse(job.getSource());
        auditRepo.save(AiConfigAudit.builder()
                .actor(actor)
                .action("Bulk uploaded documents (batch)")
                .detail(committed + "/" + files.size() + " file(s), " + totalChunks + " chunk(s) (" + corpora + " corpus)")
                .build());
        
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    LEGACY INGESTION COMPLETE                             ║");
        log.info("╠══════════════════════════════════════════════════════════════════════════╣");
        log.info("║ Result: {} ({}/{} docs, {} chunks)                                       ",
                job.getStatus(), committed, files.size(), totalChunks);
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
    }

    /**
     * Batch deactivates all existing chunks for a document.
     * Deletes vectors in ONE call, then batch-updates registry.
     */
    private void deactivateExisting(String docId) {
        List<KbChunkRegistry> existing = registry.findAll().stream()
                .filter(r -> r.isActive() && docId.equals(r.getDocId()))
                .toList();
        if (existing.isEmpty()) {
            log.trace("    → No existing chunks to deactivate");
            return;
        }
        log.debug("    → Found {} existing chunk(s) to deactivate", existing.size());
        
        // Batch delete vectors
        List<String> vectorIds = existing.stream()
                .filter(r -> r.getVectorId() != null)
                .map(r -> r.getVectorId().toString())
                .toList();
        try {
            if (!vectorIds.isEmpty()) {
                vectorStore.delete(vectorIds);
                log.trace("    → Batch deleted {} vector(s) from store", vectorIds.size());
            }
        } catch (Exception e) {
            log.warn("    → Could not delete old vectors for {}: {}", docId, e.getMessage());
        }
        
        // Batch update registry
        existing.forEach(r -> { r.setActive(false); r.setVectorId(null); });
        registry.saveAll(existing);
        log.trace("    → Marked {} registry entries as inactive", existing.size());
    }

    /** Simple fixed-size splitter for plain text that has no markdown headings. */
    private List<ChunkDocument> fallbackSplit(String content, String docId, String source, String docType) {
        List<ChunkDocument> out = new ArrayList<>();
        String text = content.strip();
        if (text.isEmpty()) return out;
        int size = 1200;
        int part = 1;
        for (int start = 0; start < text.length(); start += size, part++) {
            String body = text.substring(start, Math.min(text.length(), start + size));
            String section = "Part " + part;
            Map<String, Object> meta = new HashMap<>();
            meta.put("doc_id", docId);
            meta.put("section", section);
            meta.put("source", source.toLowerCase());
            meta.put("doc_type", docType);
            out.add(ChunkDocument.builder()
                    .docId(docId)
                    .section(section)
                    .rawContent(body)
                    .embedContent(docId + " > " + section + "\n\n" + body)
                    .metadata(meta)
                    .build());
        }
        return out;
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private String extension(String name) {
        int i = name.lastIndexOf('.');
        return i >= 0 ? name.substring(i + 1).toLowerCase() : "";
    }

    private String stripExtension(String name) {
        int i = name.lastIndexOf('.');
        return i >= 0 ? name.substring(0, i) : name;
    }

    private String slug(String s) {
        return s.trim().toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    /**
     * Stable relative storage path for a document's source file, derived from its docId so a
     * re-upload of the same document overwrites the same file. Preserves the original extension.
     */
    private String relativePathFor(String docId, String fileName) {
        String ext = extension(fileName);
        if (ext.isBlank()) ext = "md";
        String safe = docId.replace("\\", "/").replaceAll("[^A-Za-z0-9/_-]", "-");
        return safe + "." + ext;
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }
}
