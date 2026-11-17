package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.RagBuilderDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ChunkingStrategy;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelType;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfileBuildStatus;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RuntimeProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.ingestion.IngestionJobService;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiConfigAuditRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiModelConfigRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.ChunkingStrategyRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RagProfileRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RuntimeProfileRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.VectorStoreResolver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Business logic for the RAG Builder (Section 10.x):
 * <ul>
 *   <li>CRUD for named {@link ChunkingStrategy} rows.</li>
 *   <li>CRUD for composable {@link RagProfile} rows, each referencing embedding/LLM/reranker
 *       models from the registry plus a chunking strategy.</li>
 *   <li>Activation of exactly one profile, which promotes its referenced models to registry
 *       defaults and folds its query-time settings into the current {@link RuntimeProfile}.</li>
 * </ul>
 */
@Service
@Slf4j
public class RagBuilderService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** STOMP topic for migration progress updates. UI subscribes to /topic/ai.migration.{profileId} */
    public static final String MIGRATION_TOPIC_PREFIX = "/topic/ai.migration.";

    private final ChunkingStrategyRepository chunkingRepo;
    private final RagProfileRepository profileRepo;
    private final AiModelConfigRepository modelRepo;
    private final RuntimeProfileRepository runtimeRepo;
    private final AiConfigAuditRepository auditRepo;
    private final ModelResolver modelResolver;
    private final VectorStoreResolver vectorStoreResolver;
    private final IngestionJobService ingestionJobService;
    private final SimpMessagingTemplate messagingTemplate;

    /** Single-build rule: only one migration at a time. */
    private final AtomicBoolean migrationInFlight = new AtomicBoolean(false);

    private final ExecutorService migrationWorker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "rag-migration-worker");
        t.setDaemon(true);
        return t;
    });

    public RagBuilderService(ChunkingStrategyRepository chunkingRepo,
                             RagProfileRepository profileRepo,
                             AiModelConfigRepository modelRepo,
                             RuntimeProfileRepository runtimeRepo,
                             AiConfigAuditRepository auditRepo,
                             ModelResolver modelResolver,
                             VectorStoreResolver vectorStoreResolver,
                             IngestionJobService ingestionJobService,
                             SimpMessagingTemplate messagingTemplate) {
        this.chunkingRepo = chunkingRepo;
        this.profileRepo = profileRepo;
        this.modelRepo = modelRepo;
        this.runtimeRepo = runtimeRepo;
        this.auditRepo = auditRepo;
        this.modelResolver = modelResolver;
        this.vectorStoreResolver = vectorStoreResolver;
        this.ingestionJobService = ingestionJobService;
        this.messagingTemplate = messagingTemplate;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Chunking strategies
    // ══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<ChunkingStrategyDto> listChunkingStrategies() {
        return chunkingRepo.findAllByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    @Transactional
    public ChunkingStrategyDto createChunkingStrategy(ChunkingStrategyRequest req) {
        validateStrategy(req);
        ChunkingStrategy s = ChunkingStrategy.builder()
                .name(req.name().trim())
                .description(req.description())
                .type(req.type())
                .params(req.params())
                .createdBy(currentUser())
                .createdAt(LocalDateTime.now())
                .build();
        ChunkingStrategy saved = chunkingRepo.save(s);
        audit("Created chunking strategy", saved.getName() + " (" + saved.getType() + ")");
        return toDto(saved);
    }

    @Transactional
    public ChunkingStrategyDto updateChunkingStrategy(UUID id, ChunkingStrategyRequest req) {
        validateStrategy(req);
        ChunkingStrategy s = requireStrategy(id);
        s.setName(req.name().trim());
        s.setDescription(req.description());
        s.setType(req.type());
        s.setParams(req.params());
        ChunkingStrategy saved = chunkingRepo.save(s);
        audit("Updated chunking strategy", saved.getName() + " (" + saved.getType() + ")");
        return toDto(saved);
    }

    @Transactional
    public void deleteChunkingStrategy(UUID id) {
        ChunkingStrategy s = requireStrategy(id);
        boolean inUse = profileRepo.findAll().stream()
                .anyMatch(p -> id.equals(p.getChunkingStrategyId()));
        if (inUse) {
            throw new IllegalStateException(
                    "Chunking strategy \"" + s.getName() + "\" is referenced by one or more RAG profiles. "
                            + "Point those profiles at another strategy before deleting it.");
        }
        chunkingRepo.delete(s);
        audit("Deleted chunking strategy", s.getName());
    }

    // ══════════════════════════════════════════════════════════════════════════
    // RAG profiles
    // ══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<RagProfileDto> listProfiles() {
        return profileRepo.findAllByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    @Transactional
    public RagProfileDto createProfile(RagProfileRequest req) {
        validateProfile(req);
        RagProfile p = RagProfile.builder()
                .name(req.name().trim())
                .description(req.description())
                .embeddingModelId(parseId(req.embeddingModelId()))
                .llmModelId(parseId(req.llmModelId()))
                .orchestratorLlmModelId(parseId(req.orchestratorLlmModelId()))
                .rerankEnabled(req.rerankEnabled())
                .rerankModelId(req.rerankEnabled() ? parseId(req.rerankModelId()) : null)
                .chunkingStrategyId(parseId(req.chunkingStrategyId()))
                .topK(req.topK() == null ? 8 : req.topK())
                .similarityFloor(req.similarityFloor() == null ? 0.62 : req.similarityFloor())
                .systemPrompt(req.systemPrompt())
                .active(false)
                .createdBy(currentUser())
                .createdAt(LocalDateTime.now())
                .build();
        RagProfile saved = profileRepo.save(p);
        audit("Created RAG profile", saved.getName());
        return toDto(saved);
    }

    @Transactional
    public RagProfileDto updateProfile(UUID id, RagProfileRequest req) {
        validateProfile(req);
        RagProfile p = requireProfile(id);

        // Detect whether embedding model or chunking strategy is changing. Either change invalidates
        // the existing vectors (re-embed) or requires re-chunking, so for an ACTIVE profile we must
        // NOT eagerly re-apply the new composition to the live pipeline — that would point retrieval
        // at a model whose vectors don't exist yet. Instead the caller re-activates the profile,
        // which runs the background migration (new vector table + re-embed). The UI warns the user
        // and asks for confirmation before doing so.
        UUID newEmbeddingId = parseId(req.embeddingModelId());
        UUID newChunkingId  = parseId(req.chunkingStrategyId());
        boolean embeddingChanged = !java.util.Objects.equals(newEmbeddingId, p.getEmbeddingModelId());
        boolean chunkingChanged  = !java.util.Objects.equals(newChunkingId, p.getChunkingStrategyId());
        boolean migrationImpacting = embeddingChanged || chunkingChanged;

        p.setName(req.name().trim());
        p.setDescription(req.description());
        p.setEmbeddingModelId(newEmbeddingId);
        p.setLlmModelId(parseId(req.llmModelId()));
        p.setOrchestratorLlmModelId(parseId(req.orchestratorLlmModelId()));
        p.setRerankEnabled(req.rerankEnabled());
        p.setRerankModelId(req.rerankEnabled() ? parseId(req.rerankModelId()) : null);
        p.setChunkingStrategyId(newChunkingId);
        p.setTopK(req.topK() == null ? p.getTopK() : req.topK());
        p.setSimilarityFloor(req.similarityFloor() == null ? p.getSimilarityFloor() : req.similarityFloor());
        p.setSystemPrompt(req.systemPrompt());
        RagProfile saved = profileRepo.save(p);
        audit("Updated RAG profile", saved.getName());
        // Re-apply to the live pipeline only for non-migration-impacting edits (LLM, re-rank,
        // top-K, similarity floor, system prompt). Embedding/chunking changes on an active profile
        // are applied by the subsequent re-activation/migration, not here.
        if (saved.isActive() && migrationImpacting) {
            // Signal that the active profile's vectors are now stale so re-activation migrates
            // (this is how a chunking-only change is detected — see activateProfile self-check).
            saved.setBuildStatus(RagProfileBuildStatus.PENDING);
            saved = profileRepo.save(saved);
        } else if (saved.isActive()) {
            applyToPipeline(saved);
        }
        return toDto(saved);
    }

    @Transactional
    public void deleteProfile(UUID id) {
        RagProfile p = requireProfile(id);
        if (p.isActive()) {
            throw new IllegalStateException(
                    "\"" + p.getName() + "\" is the active profile. Activate another profile before deleting it.");
        }
        profileRepo.delete(p);
        audit("Deleted RAG profile", p.getName());
    }

    /**
     * Build/activate a profile. Implements zero-downtime migration:
     *
     * <ol>
     *   <li>If embedding model/dimension unchanged from the currently-running profile → simple swap.</li>
     *   <li>If embedding changed → background migration:
     *       <ul>
     *         <li>Generate new table name {@code vector_store_<profileId>_<ts>}</li>
     *         <li>Create new PgVectorStore for the new dimension</li>
     *         <li>Re-embed all documents from persistent storage into the new table</li>
     *         <li>Old profile keeps serving during migration</li>
     *         <li>On success: atomic swap (update profile's vectorTable, set active, deactivate old)</li>
     *         <li>On failure: log, keep old serving, mark profile FAILED</li>
     *       </ul>
     *   </li>
     * </ol>
     *
     * <p>Single-build rule: rejects concurrent activations while a migration is in flight.
     */
    @Transactional
    public RagProfileDto activateProfile(UUID id) {
        log.info("");
        log.info("════════════════════════════════════════════════════════════════════════════");
        log.info("  ACTIVATE PROFILE REQUEST: {}", id);
        log.info("════════════════════════════════════════════════════════════════════════════");
        
        RagProfile target = requireProfile(id);
        log.info("  → Target profile: '{}' (buildStatus: {})", target.getName(), target.getBuildStatus());

        // Validate references still exist.
        AiModelConfig targetLlm = requireModel(target.getLlmModelId(), ModelType.LLM, "LLM");
        AiModelConfig targetEmbedding = requireModel(target.getEmbeddingModelId(), ModelType.EMBEDDING, "embedding");
        log.info("  → Target LLM: {} ({})", targetLlm.getName(), targetLlm.getProvider());
        log.info("  → Target Embedding: {} ({}, {}d)", targetEmbedding.getName(), 
                targetEmbedding.getProvider(), targetEmbedding.getDimension());
        
        if (target.isRerankEnabled()) {
            AiModelConfig targetReranker = requireModel(target.getRerankModelId(), ModelType.RERANKER, "reranker");
            log.info("  → Target Reranker: {} ({})", targetReranker.getName(), targetReranker.getProvider());
        }

        // Find currently-running profile (if any) to detect embedding changes.
        Optional<RagProfile> currentlyRunning = profileRepo.findFirstByActiveTrue();
        
        if (currentlyRunning.isPresent()) {
            RagProfile running = currentlyRunning.get();
            log.info("  → Currently running: '{}' (table: {}, {}d)", 
                    running.getName(), running.getVectorTable(), running.getEmbeddingDimension());
        } else {
            log.info("  → Currently running: (none)");
        }

        // Determine if this is a simple swap or requires migration.
        boolean needsMigration = currentlyRunning.map(running -> {
            // If target is already the running profile, it normally needs no action — UNLESS its
            // embedding model / dimension was changed since its vectors were built (a self-edit),
            // in which case the existing vectors are stale and we must re-embed.
            if (running.getId().equals(id)) {
                boolean selfModelChanged = target.getEmbeddingModelName() == null
                        || !target.getEmbeddingModelName().equals(targetEmbedding.getName());
                boolean selfDimChanged = targetEmbedding.getDimension() != null
                        && target.getEmbeddingDimension() != null
                        && !targetEmbedding.getDimension().equals(target.getEmbeddingDimension());
                // A migration-impacting edit (see updateProfile) flips buildStatus away from READY.
                // This is what catches a chunking-only change on the active profile, which we can't
                // otherwise detect (the profile records built-with embedding, but not chunking).
                boolean markedForRebuild = target.getBuildStatus() != RagProfileBuildStatus.READY;
                boolean selfNeedsMigration = selfModelChanged || selfDimChanged || markedForRebuild;
                log.info("  → Target IS the running profile — self migration: {} (embeddingChanged={}, dimChanged={}, markedForRebuild={}; built with {}/{}d, now {}/{}d)",
                        selfNeedsMigration, selfModelChanged, selfDimChanged, markedForRebuild,
                        target.getEmbeddingModelName(), target.getEmbeddingDimension(),
                        targetEmbedding.getName(), targetEmbedding.getDimension());
                return selfNeedsMigration;
            }

            // Migration needed if embedding model OR dimension differs.
            boolean modelChanged = !targetEmbedding.getId().equals(running.getEmbeddingModelId());
            boolean dimChanged = targetEmbedding.getDimension() != null
                    && running.getEmbeddingDimension() != null
                    && !targetEmbedding.getDimension().equals(running.getEmbeddingDimension());
            
            // Migration also needed if chunking strategy differs (docs need re-chunking).
            boolean chunkingChanged = target.getChunkingStrategyId() != null
                    && running.getChunkingStrategyId() != null
                    && !target.getChunkingStrategyId().equals(running.getChunkingStrategyId());

            log.info("  → Embedding model changed: {} (target: {} vs running: {})", 
                    modelChanged, targetEmbedding.getId(), running.getEmbeddingModelId());
            log.info("  → Dimension changed: {} (target: {}d vs running: {}d)", 
                    dimChanged, targetEmbedding.getDimension(), running.getEmbeddingDimension());
            log.info("  → Chunking strategy changed: {} (target: {} vs running: {})",
                    chunkingChanged, target.getChunkingStrategyId(), running.getChunkingStrategyId());

            return modelChanged || dimChanged || chunkingChanged;
        }).orElse(target.getBuildStatus() != RagProfileBuildStatus.READY);

        if (!currentlyRunning.isPresent() && target.getBuildStatus() != RagProfileBuildStatus.READY) {
            log.info("  → Decision: No running profile and target not READY — migration needed");
        }

        log.info("  → DECISION: {}", needsMigration ? "MIGRATION REQUIRED" : "SIMPLE SWAP");
        log.info("");

        if (needsMigration) {
            return startMigration(target, targetEmbedding, currentlyRunning.orElse(null));
        } else {
            return simpleSwap(target, targetEmbedding, currentlyRunning.orElse(null));
        }
    }

    /**
     * Simple activation — no embedding migration needed. Old profile deactivated, new activated.
     *
     * <p>Even without a re-embed, we record the embedding model name + dimension the profile is
     * (now) serving with. Without this, a profile activated via simple-swap keeps a NULL dimension
     * and the default {@code vector_store} table, which breaks profile-aware ingestion/query and
     * the self-edit migration detection.
     */
    private RagProfileDto simpleSwap(RagProfile target, AiModelConfig embeddingConfig, RagProfile oldRunning) {
        log.info("Simple swap: activating '{}' (no embedding migration)", target.getName());

        // Deactivate old
        if (oldRunning != null && !oldRunning.getId().equals(target.getId())) {
            oldRunning.setActive(false);
            profileRepo.save(oldRunning);
        }

        // Record the embedding metadata this profile serves with (idempotent for repeat swaps).
        target.setEmbeddingModelName(embeddingConfig.getName());
        if (embeddingConfig.getDimension() != null) {
            target.setEmbeddingDimension(embeddingConfig.getDimension());
        }
        if (target.getVectorTable() == null || target.getVectorTable().isBlank()) {
            target.setVectorTable("vector_store");
        }

        // Activate target
        target.setActive(true);
        target.setActivatedAt(LocalDateTime.now());
        target.setBuildStatus(RagProfileBuildStatus.READY);
        RagProfile saved = profileRepo.save(target);

        applyToPipeline(saved);
        modelResolver.invalidateCaches();
        audit("Activated RAG profile", saved.getName() + " (simple swap, no migration)");
        return toDto(saved);
    }

    /**
     * Start background migration to rebuild vectors for a new embedding model/dimension.
     * Returns immediately — old profile keeps serving until migration completes.
     */
    private RagProfileDto startMigration(RagProfile target, AiModelConfig embeddingConfig,
                                         RagProfile oldRunning) {
        if (!migrationInFlight.compareAndSet(false, true)) {
            throw new IllegalStateException(
                    "A migration is already in progress. Wait for it to complete before activating another profile.");
        }

        // Generate new table name
        String newTable = "vector_store_" + target.getId().toString().substring(0, 8) + "_"
                + System.currentTimeMillis();
        int dimension = embeddingConfig.getDimension() != null ? embeddingConfig.getDimension() : 768;

        log.info("");
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    RAG MIGRATION INITIATED                               ║");
        log.info("╠══════════════════════════════════════════════════════════════════════════╣");
        log.info("║ Target Profile: {}                                                       ", target.getName());
        log.info("║ Target Table:   {}                                                       ", newTable);
        log.info("║ Embedding Model: {} ({})                                                 ", embeddingConfig.getName(), embeddingConfig.getProvider());
        log.info("║ Dimension: {}                                                            ", dimension);
        log.info("╠══════════════════════════════════════════════════════════════════════════╣");
        if (oldRunning != null) {
            log.info("║ Currently Running: '{}' (table: {})                                      ", 
                    oldRunning.getName(), oldRunning.getVectorTable());
            log.info("║ → Old profile will continue serving during migration                     ║");
        } else {
            log.info("║ Currently Running: (none)                                                ║");
            log.info("║ → This is a fresh build                                                  ║");
        }
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
        log.info("");

        // Mark target as BUILDING
        log.info("  → Marking profile '{}' as BUILDING", target.getName());
        target.setBuildStatus(RagProfileBuildStatus.BUILDING);
        target.setBuildMessage("Migration started — re-embedding into " + newTable);
        target.setVectorTable(newTable);
        target.setEmbeddingDimension(dimension);
        target.setEmbeddingModelName(embeddingConfig.getName());
        profileRepo.save(target);
        log.info("  ✓ Profile marked as BUILDING");

        final String actor = currentUser();
        final UUID targetId = target.getId();
        final UUID oldRunningId = oldRunning != null ? oldRunning.getId() : null;

        // Send initial "STARTED" notification via WebSocket
        publishProgress(MigrationProgress.started(targetId.toString(), target.getName(), newTable));

        // Run migration in background
        log.info("  → Submitting migration job to background worker...");
        migrationWorker.submit(() -> runMigration(targetId, oldRunningId, embeddingConfig, newTable, dimension, actor));
        log.info("  ✓ Migration job submitted — handler returning immediately");
        log.info("");

        audit("Started RAG migration", target.getName() + " → " + newTable + " (" + embeddingConfig.getName() + " " + dimension + "d)");
        return toDto(target);
    }

    /**
     * Background migration worker: creates new vector table, re-embeds all docs, then swaps.
     * Pushes real-time progress updates via WebSocket to /topic/ai.migration.{profileId}
     */
    private void runMigration(UUID targetId, UUID oldRunningId, AiModelConfig embeddingConfig,
                              String newTable, int dimension, String actor) {
        long migrationStart = System.currentTimeMillis();
        String profileId = targetId.toString();
        String profileName = profileRepo.findById(targetId).map(RagProfile::getName).orElse("Unknown");
        
        // Track progress
        int docsTotal = 0, docsProcessed = 0, chunksEmbedded = 0;
        
        try {
            // ═══════════════════════════════════════════════════════════════════════
            // STAGE 1: Initialize vector store
            // ═══════════════════════════════════════════════════════════════════════
            log.info("┌─────────────────────────────────────────────────────────────────────────┐");
            log.info("│ STAGE 1/5: INITIALIZING VECTOR STORE                                   │");
            log.info("└─────────────────────────────────────────────────────────────────────────┘");
            log.info("  → Creating PgVectorStore for table '{}' ({}d)", newTable, dimension);
            log.info("  → Embedding model: {} (provider: {})", embeddingConfig.getName(), embeddingConfig.getProvider());
            
            publishProgress(MigrationProgress.stage(profileId, profileName, 1, 
                    "Initializing Vector Store",
                    "Creating table '" + newTable + "' with " + dimension + "d vectors...",
                    10, newTable, 0, 0, 0, elapsed(migrationStart)));
            updateBuildMessage(targetId, "Stage 1/5: Creating vector store table...");
            
            long stageStart = System.currentTimeMillis();
            org.springframework.ai.vectorstore.VectorStore targetStore =
                    vectorStoreResolver.resolve(newTable, dimension, embeddingConfig);
            log.info("  ✓ Vector store created in {}ms", System.currentTimeMillis() - stageStart);

            // ═══════════════════════════════════════════════════════════════════════
            // STAGE 2: Verify table exists
            // ═══════════════════════════════════════════════════════════════════════
            log.info("┌─────────────────────────────────────────────────────────────────────────┐");
            log.info("│ STAGE 2/5: VERIFYING TABLE CREATION                                    │");
            log.info("└─────────────────────────────────────────────────────────────────────────┘");
            
            publishProgress(MigrationProgress.stage(profileId, profileName, 2,
                    "Verifying Table Creation",
                    "Checking table '" + newTable + "' exists in database...",
                    20, newTable, 0, 0, 0, elapsed(migrationStart)));
            updateBuildMessage(targetId, "Stage 2/5: Verifying table creation...");
            
            if (!vectorStoreResolver.tableExists(newTable)) {
                throw new RuntimeException("Table '" + newTable + "' was not created successfully");
            }
            log.info("  ✓ Table '{}' verified in database", newTable);

            // ═══════════════════════════════════════════════════════════════════════
            // STAGE 3: Re-embed all documents
            // ═══════════════════════════════════════════════════════════════════════
            log.info("┌─────────────────────────────────────────────────────────────────────────┐");
            log.info("│ STAGE 3/5: RE-EMBEDDING DOCUMENTS                                      │");
            log.info("└─────────────────────────────────────────────────────────────────────────┘");
            log.info("  → Target table: {}", newTable);
            log.info("  → Embedding model: {} ({}d)", embeddingConfig.getName(), dimension);
            
            publishProgress(MigrationProgress.stage(profileId, profileName, 3,
                    "Re-embedding Documents",
                    "Reading documents from storage and generating new embeddings...",
                    30, newTable, 0, 0, 0, elapsed(migrationStart)));
            updateBuildMessage(targetId, "Stage 3/5: Re-embedding documents...");
            
            stageStart = System.currentTimeMillis();
            
            // Use progress callback to publish real-time per-document updates
            final long embeddingStart = migrationStart;
            Map<String, Integer> result = ingestionJobService.reIngestAll(
                    targetStore, embeddingConfig.getName(), dimension,
                    progress -> {
                        // Calculate percent: Stage 3 spans 30% to 70%, so 40% range for documents
                        int docPercent = progress.docsTotal() > 0 
                            ? (progress.docsProcessed() * 40) / progress.docsTotal() 
                            : 0;
                        int totalPercent = 30 + docPercent;
                        
                        String message = progress.docsProcessed() + "/" + progress.docsTotal() + 
                                " documents, " + progress.chunksEmbedded() + " chunks";
                        if (progress.currentDocId() != null) {
                            message += " (last: " + progress.currentDocId() + ")";
                        }
                        
                        publishProgress(MigrationProgress.stage(profileId, profileName, 3,
                                "Re-embedding Documents", message, totalPercent, newTable,
                                progress.docsTotal(), progress.docsProcessed(), 
                                progress.chunksEmbedded(), elapsed(embeddingStart)));
                    });

            docsTotal = result.getOrDefault("total", 0);
            docsProcessed = result.getOrDefault("success", 0);
            int failed = result.getOrDefault("failed", 0);
            chunksEmbedded = result.getOrDefault("chunks", 0);
            long embedTime = System.currentTimeMillis() - stageStart;
            
            log.info("  ✓ Re-embedding complete in {}ms", embedTime);
            log.info("    → Documents: {}/{} successful ({} failed)", docsProcessed, docsTotal, failed);
            log.info("    → Chunks embedded: {}", chunksEmbedded);
            log.info("    → Avg time per doc: {}ms", docsTotal > 0 ? embedTime / docsTotal : 0);

            // Final Stage 3 progress update
            publishProgress(MigrationProgress.stage(profileId, profileName, 3,
                    "Re-embedding Documents",
                    docsProcessed + "/" + docsTotal + " documents processed, " + chunksEmbedded + " chunks embedded",
                    70, newTable, docsTotal, docsProcessed, chunksEmbedded, elapsed(migrationStart)));

            if (docsProcessed == 0 && docsTotal > 0) {
                throw new RuntimeException("All " + docsTotal + " documents failed to re-embed");
            }

            // ═══════════════════════════════════════════════════════════════════════
            // STAGE 4: Verify embeddings
            // ═══════════════════════════════════════════════════════════════════════
            log.info("┌─────────────────────────────────────────────────────────────────────────┐");
            log.info("│ STAGE 4/5: VERIFYING EMBEDDINGS                                        │");
            log.info("└─────────────────────────────────────────────────────────────────────────┘");
            
            publishProgress(MigrationProgress.stage(profileId, profileName, 4,
                    "Verifying Embeddings",
                    "Checking vector counts in new table...",
                    80, newTable, docsTotal, docsProcessed, chunksEmbedded, elapsed(migrationStart)));
            updateBuildMessage(targetId, "Stage 4/5: Verifying embeddings...");
            
            long rowCount = vectorStoreResolver.getRowCount(newTable);
            log.info("  → Rows in '{}': {}", newTable, rowCount);
            
            if (rowCount == 0 && chunksEmbedded > 0) {
                log.warn("  ⚠ Expected {} chunks but table is empty!", chunksEmbedded);
            } else {
                log.info("  ✓ Embeddings verified ({} vectors in table)", rowCount);
            }

            // ═══════════════════════════════════════════════════════════════════════
            // STAGE 5: Atomic swap
            // ═══════════════════════════════════════════════════════════════════════
            log.info("┌─────────────────────────────────────────────────────────────────────────┐");
            log.info("│ STAGE 5/5: ATOMIC SWAP                                                 │");
            log.info("└─────────────────────────────────────────────────────────────────────────┘");
            
            publishProgress(MigrationProgress.stage(profileId, profileName, 5,
                    "Atomic Swap",
                    "Activating new profile and deactivating old...",
                    90, newTable, docsTotal, docsProcessed, chunksEmbedded, elapsed(migrationStart)));
            updateBuildMessage(targetId, "Stage 5/5: Performing atomic swap...");

            RagProfile target = profileRepo.findById(targetId)
                    .orElseThrow(() -> new RuntimeException("Target profile disappeared during migration"));

            // Deactivate old running profile
            if (oldRunningId != null) {
                profileRepo.findById(oldRunningId).ifPresent(old -> {
                    log.info("  → Deactivating old profile: '{}'", old.getName());
                    old.setActive(false);
                    profileRepo.save(old);
                    log.info("  ✓ Old profile deactivated");
                });
            }

            // Activate target — ensure migration metadata is set (in case it was lost during the async gap)
            log.info("  → Activating new profile: '{}'", target.getName());
            target.setVectorTable(newTable);
            target.setEmbeddingDimension(dimension);
            target.setEmbeddingModelName(embeddingConfig.getName());
            target.setBuildStatus(RagProfileBuildStatus.READY);
            target.setLastBuildAt(LocalDateTime.now());
            target.setBuildMessage(docsProcessed + "/" + docsTotal + " docs, " + chunksEmbedded + " chunks embedded");
            target.setActive(true);
            target.setActivatedAt(LocalDateTime.now());
            profileRepo.save(target);
            log.info("  ✓ New profile activated (table: {}, {}d, model: {})", newTable, dimension, embeddingConfig.getName());

            // Apply to pipeline
            log.info("  → Applying pipeline settings...");
            applyToPipelineById(targetId);
            modelResolver.invalidateCaches();
            log.info("  ✓ Pipeline updated, caches invalidated");

            // Audit
            auditRepo.save(AiConfigAudit.builder()
                    .actor(actor)
                    .action("Completed RAG migration")
                    .detail(target.getName() + " is now active (" + docsProcessed + "/" + docsTotal + " docs, " + chunksEmbedded + " chunks)")
                    .build());

            long totalTime = System.currentTimeMillis() - migrationStart;
            
            // Final success notification
            publishProgress(MigrationProgress.completed(profileId, profileName, newTable,
                    docsTotal, docsProcessed, chunksEmbedded, totalTime));
            
            log.info("╔══════════════════════════════════════════════════════════════════════════╗");
            log.info("║                    RAG MIGRATION COMPLETE                                ║");
            log.info("╠══════════════════════════════════════════════════════════════════════════╣");
            log.info("║ Profile: '{}'                                                            ", target.getName());
            log.info("║ Table: {} ({} vectors)                                                   ", newTable, rowCount);
            log.info("║ Documents: {}/{} successful                                              ", docsProcessed, docsTotal);
            log.info("║ Chunks: {}                                                               ", chunksEmbedded);
            log.info("║ Total time: {}ms ({} seconds)                                            ", totalTime, totalTime / 1000);
            log.info("╚══════════════════════════════════════════════════════════════════════════╝");

        } catch (Exception e) {
            long failTime = System.currentTimeMillis() - migrationStart;
            
            // Send failure notification
            publishProgress(MigrationProgress.failed(profileId, profileName, newTable, 
                    e.getMessage(), failTime));
            
            log.error("╔══════════════════════════════════════════════════════════════════════════╗");
            log.error("║                    RAG MIGRATION FAILED                                  ║");
            log.error("╠══════════════════════════════════════════════════════════════════════════╣");
            log.error("║ Error: {}                                                                ", e.getMessage());
            log.error("║ Time elapsed: {}ms                                                       ", failTime);
            log.error("╚══════════════════════════════════════════════════════════════════════════╝");
            log.error("Full stack trace:", e);

            profileRepo.findById(targetId).ifPresent(target -> {
                target.setBuildStatus(RagProfileBuildStatus.FAILED);
                target.setBuildMessage("Migration failed: " + e.getMessage());
                profileRepo.save(target);
            });

            auditRepo.save(AiConfigAudit.builder()
                    .actor(actor)
                    .action("RAG migration failed")
                    .detail(e.getMessage())
                    .build());

            // Clean up the partially-built table
            log.info("  → Cleaning up partial migration table: {}", newTable);
            try {
                vectorStoreResolver.dropTable(newTable);
                log.info("  ✓ Dropped partial migration table: {}", newTable);
            } catch (Exception dropErr) {
                log.warn("  ⚠ Could not drop partial table '{}': {}", newTable, dropErr.getMessage());
            }
        } finally {
            migrationInFlight.set(false);
            log.info("  → Migration lock released");
        }
    }

    /** Update the build message in the database (for UI polling). */
    private void updateBuildMessage(UUID profileId, String message) {
        profileRepo.findById(profileId).ifPresent(p -> {
            p.setBuildMessage(message);
            profileRepo.save(p);
        });
    }

    /** Apply pipeline settings by profile ID (for use from background thread). */
    private void applyToPipelineById(UUID profileId) {
        profileRepo.findById(profileId).ifPresent(this::applyToPipeline);
    }

    /** Publish migration progress via WebSocket. */
    private void publishProgress(MigrationProgress progress) {
        try {
            String topic = MIGRATION_TOPIC_PREFIX + progress.profileId();
            messagingTemplate.convertAndSend(topic, progress);
            log.debug("  → Published migration progress to {}: stage={}, percent={}%", 
                    topic, progress.stage(), progress.percent());
        } catch (Exception e) {
            log.warn("Could not publish migration progress: {}", e.getMessage());
        }
    }

    /** Calculate elapsed time since start. */
    private long elapsed(long startTime) {
        return System.currentTimeMillis() - startTime;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Activation side-effects
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Makes the profile's referenced models the registry defaults for their type and folds its
     * query-time settings into the current runtime profile.
     */
    private void applyToPipeline(RagProfile p) {
        setDefaultModel(p.getEmbeddingModelId(), ModelType.EMBEDDING);
        setDefaultModel(p.getLlmModelId(), ModelType.LLM);
        if (p.isRerankEnabled() && p.getRerankModelId() != null) {
            setDefaultModel(p.getRerankModelId(), ModelType.RERANKER);
        }

        runtimeRepo.findFirstByCurrentTrueOrderByVersionDesc().ifPresent(rt -> {
            rt.setTopK(p.getTopK());
            rt.setSimilarityFloor(p.getSimilarityFloor());
            rt.setRerankEnabled(p.isRerankEnabled());

            AiModelConfig llm = p.getLlmModelId() == null ? null : modelRepo.findById(p.getLlmModelId()).orElse(null);
            if (llm != null) {
                rt.setChatProvider(llm.getProvider() == null ? rt.getChatProvider() : llm.getProvider().name());
                rt.setChatModel(llm.getName());
                rt.setChatBaseUrl(llm.getBaseUrl());
                if (llm.getTemperature() != null) rt.setTemperature(llm.getTemperature());
                if (llm.getMaxOutputTokens() != null) rt.setMaxOutputTokens(llm.getMaxOutputTokens());
                if (llm.getContextWindow() != null) rt.setContextWindow(llm.getContextWindow());
                if (llm.getSupportsTools() != null) rt.setSupportsTools(llm.getSupportsTools());
                if (llm.getSupportsJsonSchema() != null) rt.setSupportsJsonSchema(llm.getSupportsJsonSchema());
                if (llm.getSupportsStreaming() != null) rt.setSupportsStreaming(llm.getSupportsStreaming());
            }

            AiModelConfig rerank = (p.isRerankEnabled() && p.getRerankModelId() != null)
                    ? modelRepo.findById(p.getRerankModelId()).orElse(null) : null;
            rt.setRerankModel(rerank == null ? "" : rerank.getName());

            if (p.getSystemPrompt() != null && !p.getSystemPrompt().isBlank()) {
                rt.setSystemPrompt(p.getSystemPrompt());
            }
            rt.setVersion(rt.getVersion() + 1);
            rt.setChangedBy(currentUser());
            rt.setChangedAt(LocalDateTime.now());
            runtimeRepo.save(rt);
        });
    }

    private void setDefaultModel(UUID modelId, ModelType type) {
        if (modelId == null) return;
        modelRepo.findById(modelId).ifPresent(target -> {
            modelRepo.findByModelType(type).forEach(other -> {
                if (other.isDefault() && !other.getId().equals(modelId)) {
                    other.setDefault(false);
                    modelRepo.save(other);
                }
            });
            target.setDefault(true);
            modelRepo.save(target);
        });
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Validation & helpers
    // ══════════════════════════════════════════════════════════════════════════

    private void validateStrategy(ChunkingStrategyRequest req) {
        if (req.name() == null || req.name().isBlank()) {
            throw new IllegalArgumentException("Chunking strategy name is required.");
        }
        if (req.type() == null || req.type().isBlank()) {
            throw new IllegalArgumentException("Chunking strategy type is required.");
        }
    }

    private void validateProfile(RagProfileRequest req) {
        if (req.name() == null || req.name().isBlank()) {
            throw new IllegalArgumentException("RAG profile name is required.");
        }
        if (req.embeddingModelId() == null || req.embeddingModelId().isBlank()) {
            throw new IllegalArgumentException("An embedding model must be selected.");
        }
        if (req.llmModelId() == null || req.llmModelId().isBlank()) {
            throw new IllegalArgumentException("An LLM model must be selected.");
        }
        if (req.chunkingStrategyId() == null || req.chunkingStrategyId().isBlank()) {
            throw new IllegalArgumentException("A chunking strategy must be selected.");
        }
        if (req.rerankEnabled() && (req.rerankModelId() == null || req.rerankModelId().isBlank())) {
            throw new IllegalArgumentException("Re-ranking is enabled but no re-ranker model was selected.");
        }
    }

    private AiModelConfig requireModel(UUID id, ModelType expectedType, String label) {
        if (id == null) {
            throw new IllegalArgumentException("No " + label + " model selected for this profile.");
        }
        AiModelConfig m = modelRepo.findById(id)
                .orElseThrow(() -> new IllegalStateException("The selected " + label + " model no longer exists."));
        if (m.getModelType() != expectedType) {
            throw new IllegalStateException("Selected " + label + " model is not of type " + expectedType + ".");
        }
        return m;
    }

    private ChunkingStrategy requireStrategy(UUID id) {
        return chunkingRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Chunking strategy not found: " + id));
    }

    private RagProfile requireProfile(UUID id) {
        return profileRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("RAG profile not found: " + id));
    }

    private UUID parseId(String s) {        if (s == null || s.isBlank()) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid id: " + s);
        }
    }

    private void audit(String action, String detail) {
        auditRepo.save(AiConfigAudit.builder().actor(currentUser()).action(action).detail(detail).build());
    }

    private String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "system";
    }

    private String fmt(LocalDateTime t) {
        return t == null ? "—" : t.format(FMT);
    }

    // ── Mapping ────────────────────────────────────────────────────────────────

    private ChunkingStrategyDto toDto(ChunkingStrategy s) {
        return new ChunkingStrategyDto(
                s.getId().toString(), s.getName(), s.getDescription(), s.getType(), s.getParams(),
                s.getCreatedBy(), fmt(s.getCreatedAt()), fmt(s.getUpdatedAt()));
    }

    private RagProfileDto toDto(RagProfile p) {
        // Generate the WebSocket topic for migration progress (useful when buildStatus is BUILDING)
        String migrationTopic = MIGRATION_TOPIC_PREFIX + p.getId().toString();
        
        return new RagProfileDto(
                p.getId().toString(),
                p.getName(),
                p.getDescription(),
                idStr(p.getEmbeddingModelId()), modelName(p.getEmbeddingModelId()),
                idStr(p.getLlmModelId()), modelName(p.getLlmModelId()),
                idStr(p.getOrchestratorLlmModelId()), modelName(p.getOrchestratorLlmModelId()),
                p.isRerankEnabled(),
                idStr(p.getRerankModelId()), modelName(p.getRerankModelId()),
                idStr(p.getChunkingStrategyId()), strategyName(p.getChunkingStrategyId()),
                p.getTopK(),
                p.getSimilarityFloor(),
                p.getSystemPrompt(),
                p.isActive(),
                // Vector lifecycle fields
                p.getVectorTable(),
                p.getEmbeddingDimension(),
                p.getBuildStatus() != null ? p.getBuildStatus().name() : null,
                fmt(p.getLastBuildAt()),
                p.getBuildMessage(),
                migrationTopic,
                // Audit
                p.getCreatedBy(), fmt(p.getCreatedAt()), fmt(p.getUpdatedAt()), fmt(p.getActivatedAt()));
    }

    private String idStr(UUID id) {
        return id == null ? null : id.toString();
    }

    private String modelName(UUID id) {
        if (id == null) return null;
        return modelRepo.findById(id).map(AiModelConfig::getName).orElse("(missing)");
    }

    private String strategyName(UUID id) {
        if (id == null) return null;
        return chunkingRepo.findById(id).map(ChunkingStrategy::getName).orElse("(missing)");
    }
}
