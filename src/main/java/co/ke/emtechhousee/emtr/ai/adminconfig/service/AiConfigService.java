package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.AiConfigDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.IndexProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.IndexProfileStatus;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProviderConverter;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelType;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RuntimeProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.ingestion.IndexRebuildService;
import co.ke.emtechhousee.emtr.ai.adminconfig.provider.ModelFactory;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiConfigAuditRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiModelConfigRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.IndexProfileRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RuntimeProfileRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Business logic for the AI Configuration Layer (Section 10). Persists query-time and
 * ingest-time settings, exposes read models for the admin screens, and records an audit
 * trail. The build/promote flow is a light simulation of the blue-green lifecycle — real
 * embedding is Phase-1 ingestion territory (see KbIngestionService).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiConfigService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** How long a retired profile is kept before the scheduled cleanup drops it. */
    private static final int RETIRED_RETENTION_DAYS = 30;

    private final RuntimeProfileRepository runtimeRepo;
    private final IndexProfileRepository indexRepo;
    private final AiConfigAuditRepository auditRepo;
    private final AiModelConfigRepository modelRepo;
    private final KbChunkRegistryRepository chunkRegistry;
    private final AiProperties aiProperties;
    private final ModelFactory modelFactory;
    private final ModelResolver modelResolver;
    private final IndexRebuildService indexRebuildService;

    // ── Runtime profile ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public RuntimeProfileDto getRuntimeProfile() {
        return toDto(currentRuntime());
    }

    @Transactional
    public RuntimeProfileDto updateRuntimeProfile(RuntimeProfileDto dto) {
        RuntimeProfile p = currentRuntime();
        String before = String.format("floor=%.2f, topK=%d, model=%s", p.getSimilarityFloor(), p.getTopK(), p.getChatModel());

        p.setTopK(dto.topK());
        p.setSimilarityFloor(dto.similarityFloor());
        p.setRerankEnabled(dto.rerankEnabled());
        p.setRerankModel(dto.rerankModel());
        p.setChatProvider(dto.chatProvider());
        p.setChatModel(dto.chatModel());
        p.setChatBaseUrl(dto.chatBaseUrl());
        p.setTemperature(dto.temperature());
        p.setMaxOutputTokens(dto.maxOutputTokens());
        p.setTimeoutMs(dto.timeoutMs());
        p.setContextWindow(dto.contextWindow());
        p.setSupportsTools(dto.supportsTools());
        p.setSupportsJsonSchema(dto.supportsJsonSchema());
        p.setSupportsStreaming(dto.supportsStreaming());
        p.setSystemPrompt(dto.systemPrompt());
        p.setNoAnswerMessage(dto.noAnswerMessage());
        p.setCitationsEnabled(dto.citationsEnabled());
        p.setHistoryDepth(dto.historyDepth());
        p.setRateLimitPerUser(dto.rateLimitPerUser());
        p.setDataResidencyLocalOnly(dto.dataResidencyLocalOnly());
        p.setVersion(p.getVersion() + 1);
        p.setChangedBy(currentUser());
        p.setChangedAt(LocalDateTime.now());

        RuntimeProfile saved = runtimeRepo.save(p);
        String after = String.format("floor=%.2f, topK=%d, model=%s", saved.getSimilarityFloor(), saved.getTopK(), saved.getChatModel());
        audit("Updated runtime profile", "v" + (saved.getVersion() - 1) + " → v" + saved.getVersion() + " (" + before + " ⇒ " + after + ")");
        return toDto(saved);
    }

    // ── Index profiles ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<IndexProfileDto> listIndexProfiles() {
        return indexRepo.findAllByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    @Transactional
    public IndexProfileDto createIndexProfile(CreateIndexProfileRequest req) {
        IndexProfile p = IndexProfile.builder()
                .name(req.name())
                .status(IndexProfileStatus.DRAFT)
                .embeddingProvider(req.embeddingProvider())
                .embeddingModel(req.embeddingModel())
                .embeddingBaseUrl(req.embeddingBaseUrl())
                .dimension(req.dimension())
                .batchSize(req.batchSize() == 0 ? 100 : req.batchSize())
                .chunkingStrategy(req.chunkingStrategy())
                .chunkingParams(req.chunkingParams())
                .chunkCount(0)
                .createdBy(currentUser())
                .createdAt(LocalDateTime.now())
                .build();
        IndexProfile saved = indexRepo.save(p);
        // vector table name is derived from the id, never from user input (Section 10.4)
        saved.setVectorTable("kb_vectors_" + saved.getId().toString().substring(0, 8));
        saved = indexRepo.save(saved);
        audit("Created index profile", saved.getName());
        return toDto(saved);
    }

    /**
     * Kicks off an asynchronous build-and-swap rebuild of the profile and returns immediately
     * with the STOMP topic the UI should subscribe to for live progress. The old profile keeps
     * serving queries until this one is verified and explicitly promoted.
     */
    @Transactional
    public BuildProfileResponse buildIndexProfile(UUID id) {
        IndexProfile p = requireProfile(id);
        if (p.getStatus() == IndexProfileStatus.BUILDING) {
            throw new IllegalStateException("A rebuild is already in progress for \"" + p.getName() + "\".");
        }
        String rebuildTopic = indexRebuildService.startRebuild(id, currentUser());
        audit("Started index profile rebuild", p.getName() + " (building in background)");
        // Re-read so the returned profile reflects the BUILDING status set by the rebuild service.
        IndexProfile refreshed = requireProfile(id);
        return new BuildProfileResponse(toDto(refreshed), rebuildTopic);
    }

    @Transactional
    public IndexProfileDto promoteIndexProfile(UUID id) {
        IndexProfile p = requireProfile(id);
        indexRepo.findFirstByStatus(IndexProfileStatus.ACTIVE).ifPresent(active -> {
            if (!active.getId().equals(id)) {
                active.setStatus(IndexProfileStatus.RETIRED);
                indexRepo.save(active);
            }
        });
        p.setStatus(IndexProfileStatus.ACTIVE);
        p.setPromotedAt(LocalDateTime.now());
        IndexProfile saved = indexRepo.save(p);
        audit("Promoted index profile", saved.getName() + " is now active");
        return toDto(saved);
    }

    @Transactional
    public void retireIndexProfile(UUID id) {
        IndexProfile p = requireProfile(id);
        if (p.getStatus() == IndexProfileStatus.ACTIVE) {
            throw new IllegalStateException("Promote a replacement before retiring the active profile");
        }
        p.setStatus(IndexProfileStatus.RETIRED);
        p.setRetiredAt(LocalDateTime.now());
        indexRepo.save(p);
        audit("Retired index profile", p.getName() + " (scheduled for deletion in " + RETIRED_RETENTION_DAYS + " days)");
    }

    /**
     * Permanently deletes index profiles that have been retired for longer than the retention
     * window ({@value #RETIRED_RETENTION_DAYS} days). Runs daily at 02:15. Scheduling is enabled
     * application-wide via {@code @EnableScheduling} on the main application class.
     *
     * <p>The profile's vector table is derived from its id and is dropped as part of the build-
     * and-swap contract; here we remove the profile record and audit the deletion. (Physical
     * {@code DROP TABLE} of the per-profile vector table is a DB-owned step handled by the
     * ingestion/vector layer and is intentionally not issued as raw DDL from here.)
     */
    @Scheduled(cron = "0 15 2 * * ?")
    @Transactional
    public void purgeExpiredRetiredProfiles() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(RETIRED_RETENTION_DAYS);
        List<IndexProfile> expired = indexRepo.findByStatusAndRetiredAtBefore(IndexProfileStatus.RETIRED, cutoff);
        if (expired.isEmpty()) {
            log.debug("No retired index profiles older than {} days to purge", RETIRED_RETENTION_DAYS);
            return;
        }
        for (IndexProfile p : expired) {
            log.info("Purging retired index profile {} (retired at {}, table {})",
                    p.getName(), p.getRetiredAt(), p.getVectorTable());
            indexRepo.delete(p);
            audit("Deleted retired index profile", p.getName() + " (retired > " + RETIRED_RETENTION_DAYS + " days ago · " + p.getVectorTable() + ")");
        }
        log.info("Purged {} expired retired index profile(s)", expired.size());
    }

    // ── Model registry (LLM / EMBEDDING / RERANKER) ─────────────────────────────

    @Transactional(readOnly = true)
    public List<ModelConfigDto> listModels() {
        return modelRepo.findAllByOrderByModelTypeAscCreatedAtDesc().stream().map(this::toDto).toList();
    }

    @Transactional
    public ModelConfigDto createModel(ModelConfigRequest req) {
        ModelType type = ModelType.valueOf(req.modelType());
        boolean firstOfType = modelRepo.findByModelType(type).isEmpty();
        AiModelConfig m = apply(new AiModelConfig(), req);
        m.setDefault(firstOfType); // first model of a type becomes its default
        m.setActive(true);
        m.setCreatedBy(currentUser());
        m.setCreatedAt(LocalDateTime.now());
        AiModelConfig saved = modelRepo.save(m);
        audit("Added model", type + " · " + saved.getProvider() + "/" + saved.getName());
        return toDto(saved);
    }

    @Transactional
    public ModelConfigDto updateModel(UUID id, ModelConfigRequest req) {
        AiModelConfig m = modelRepo.findById(id).orElseThrow(() -> new NoSuchElementException("Model not found: " + id));
        apply(m, req);
        AiModelConfig saved = modelRepo.save(m);
        // Invalidate caches so the pipeline picks up the new config
        modelFactory.invalidateCache(saved);
        modelResolver.invalidateCaches();
        audit("Updated model", saved.getModelType() + " · " + saved.getProvider() + "/" + saved.getName());
        return toDto(saved);
    }

    @Transactional
    public void deleteModel(UUID id) {
        AiModelConfig m = modelRepo.findById(id).orElseThrow(() -> new NoSuchElementException("Model not found: " + id));
        // Invalidate caches before deletion
        modelFactory.invalidateCache(m);
        modelResolver.invalidateCaches();
        modelRepo.delete(m);
        audit("Deleted model", m.getModelType() + " · " + m.getProvider() + "/" + m.getName());
    }

    @Transactional
    public ModelConfigDto setDefaultModel(UUID id) {
        AiModelConfig m = modelRepo.findById(id).orElseThrow(() -> new NoSuchElementException("Model not found: " + id));
        modelRepo.findByModelType(m.getModelType()).forEach(other -> {
            if (other.isDefault()) { other.setDefault(false); modelRepo.save(other); }
        });
        m.setDefault(true);
        AiModelConfig saved = modelRepo.save(m);
        // Invalidate caches so the pipeline uses the new default
        modelResolver.invalidateCaches();
        audit("Set default model", saved.getModelType() + " · " + saved.getProvider() + "/" + saved.getName());
        return toDto(saved);
    }

    private AiModelConfig apply(AiModelConfig m, ModelConfigRequest req) {
        m.setModelType(ModelType.valueOf(req.modelType()));
        m.setProvider(ModelProviderConverter.normalize(req.provider()));
        m.setName(req.name());
        m.setBaseUrl(req.baseUrl());
        m.setApiKey(req.apiKey());
        // AWS credentials (for BEDROCK provider)
        m.setAwsAccessKey(req.awsAccessKey());
        m.setAwsSecretKey(req.awsSecretKey());
        m.setAwsSessionToken(req.awsSessionToken());
        m.setAwsRegion(req.awsRegion());
        // Model parameters
        m.setDimension(req.dimension());
        m.setBatchSize(req.batchSize());
        m.setTemperature(req.temperature());
        m.setMaxOutputTokens(req.maxOutputTokens());
        m.setContextWindow(req.contextWindow());
        m.setSupportsTools(req.supportsTools());
        m.setSupportsJsonSchema(req.supportsJsonSchema());
        m.setSupportsStreaming(req.supportsStreaming());
        m.setTopN(req.topN());
        return m;
    }

    // ── Documents (derived from the chunk registry) ────────────────────────────

    @Transactional(readOnly = true)
    public List<DocumentDto> listDocuments() {
        Map<String, List<KbChunkRegistry>> byDoc = chunkRegistry.findAll().stream()
                .filter(KbChunkRegistry::isActive)
                .collect(Collectors.groupingBy(KbChunkRegistry::getDocId));

        List<DocumentDto> docs = new ArrayList<>();
        for (Map.Entry<String, List<KbChunkRegistry>> e : byDoc.entrySet()) {
            String docId = e.getKey();
            List<KbChunkRegistry> chunks = e.getValue();
            LocalDateTime last = chunks.stream()
                    .map(KbChunkRegistry::getLastIngested)
                    .filter(Objects::nonNull)
                    .max(LocalDateTime::compareTo)
                    .orElse(null);
            String version = chunks.stream().map(KbChunkRegistry::getVersion).filter(Objects::nonNull).findFirst().orElse("1");
            String[] parts = docId.split("/");
            String feature = parts[parts.length - 1].replace(".user-guide", "").replace(".reference", "").replace(".md", "");
            String module = parts.length > 1 ? parts[0] : "General";
            String source = docId.toLowerCase().contains("client") ? "CLIENT" : "PRODUCT";

            docs.add(new DocumentDto(
                    docId, feature + ".md", docId, prettify(module), prettify(feature), "User Guide",
                    source, parseVersion(version), chunks.size(), fmt(last), "INDEXED"));
        }
        docs.sort(Comparator.comparing(DocumentDto::fileName));
        return docs;
    }

    // ── Overview ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public OverviewDto getOverview() {
        long chunkCount = chunkRegistry.countByActiveTrue();
        long docCount = chunkRegistry.findAll().stream()
                .filter(KbChunkRegistry::isActive)
                .map(KbChunkRegistry::getDocId).distinct().count();
        String lastIngestion = chunkRegistry.findAll().stream()
                .map(KbChunkRegistry::getLastIngested).filter(Objects::nonNull)
                .max(LocalDateTime::compareTo).map(this::fmt).orElse("—");

        IndexProfile active = indexRepo.findFirstByStatus(IndexProfileStatus.ACTIVE).orElse(null);
        Optional<IndexProfile> building = indexRepo.findAllByOrderByCreatedAtDesc().stream()
                .filter(p -> p.getStatus() == IndexProfileStatus.BUILDING || p.getStatus() == IndexProfileStatus.VERIFYING)
                .findFirst();

        RuntimeProfile rt = currentRuntime();
        ProviderStatus chat = new ProviderStatus(
                orDefault(rt.getChatProvider(), aiProperties.getChat().getProvider()),
                orDefault(rt.getChatModel(), aiProperties.getChat().getModel()), true, 400);
        ProviderStatus embed = new ProviderStatus(
                active != null ? active.getEmbeddingProvider() : aiProperties.getEmbedding().getProvider(),
                active != null ? active.getEmbeddingModel() : aiProperties.getEmbedding().getModel(), true, 230);

        return new OverviewDto(
                active != null ? active.getName() : "No active profile",
                active != null ? active.getStatus().name() : "NONE",
                chunkCount, docCount, lastIngestion,
                0, 0.0, chat, embed,
                building.isPresent(),
                building.map(IndexProfile::getName).orElse(null),
                building.isPresent() ? 50 : 0);
    }

    // ── Audit ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AuditDto> listAudit() {
        return auditRepo.findTop100ByOrderByCreatedAtDesc().stream()
                .map(a -> new AuditDto(a.getId().toString(), a.getActor(), a.getAction(), a.getDetail(), fmt(a.getCreatedAt())))
                .toList();
    }

    // ── Test connection ────────────────────────────────────────────────────────

    public TestConnectionResult testConnection(TestConnectionRequest req) {
        long start = System.currentTimeMillis();

        // Build a transient config from the request (never persisted) so the test uses the
        // exact provider/model/credentials the admin is about to save.
        AiModelConfig cfg;
        try {
            cfg = AiModelConfig.builder()
                    .provider(ModelProviderConverter.normalize(req.provider()))
                    .name(req.model())
                    .baseUrl(req.baseUrl())
                    .apiKey(req.apiKey())
                    .awsAccessKey(req.awsAccessKey())
                    .awsSecretKey(req.awsSecretKey())
                    .awsSessionToken(req.awsSessionToken())
                    .awsRegion(req.awsRegion())
                    .dimension(req.dimension())
                    .temperature(0.0)
                    .maxOutputTokens(16)
                    .build();
        } catch (Exception e) {
            return new TestConnectionResult(false, elapsed(start), null,
                    "Invalid configuration: " + rootMessage(e));
        }

        boolean embedding = "embedding".equalsIgnoreCase(req.type());
        try {
            if (embedding) {
                cfg.setModelType(ModelType.EMBEDDING);
                EmbeddingModel model = modelFactory.buildEmbeddingModel(cfg);
                float[] vector = model.embed("connection test");
                int dim = vector != null ? vector.length : 0;
                if (dim == 0) {
                    return new TestConnectionResult(false, elapsed(start), null,
                            "Provider responded but returned an empty embedding.");
                }
                return new TestConnectionResult(true, elapsed(start), dim,
                        "Embedding model reachable — returned a " + dim + "-dim vector.");
            } else {
                // chat (and reranker, which we validate via a chat-style reachability call)
                cfg.setModelType(ModelType.LLM);
                ChatModel model = modelFactory.buildChatModel(cfg);
                String reply = model.call("ping");
                return new TestConnectionResult(true, elapsed(start), null,
                        "Chat model reachable" + (reply != null && !reply.isBlank() ? " — responded." : "."));
            }
        } catch (Exception e) {
            log.warn("Test connection failed for {}/{}: {}", req.provider(), req.model(), e.getMessage());
            return new TestConnectionResult(false, elapsed(start), null, rootMessage(e));
        }
    }

    private int elapsed(long start) {
        return (int) (System.currentTimeMillis() - start);
    }

    /** Unwrap nested causes to surface the most useful provider/network error message. */
    private String rootMessage(Throwable e) {
        Throwable cur = e;
        String msg = cur.getMessage();
        int guard = 0;
        while (cur.getCause() != null && cur.getCause() != cur && guard++ < 8) {
            cur = cur.getCause();
            if (cur.getMessage() != null && !cur.getMessage().isBlank()) {
                msg = cur.getMessage();
            }
        }
        if (msg == null || msg.isBlank()) {
            msg = e.getClass().getSimpleName();
        }
        // Keep it concise for a toast/inline message.
        return msg.length() > 300 ? msg.substring(0, 300) + "…" : msg;
    }

    // ── Chunk preview ────────────────────────────────────────────────────────

    public ChunkPreviewResult previewChunks(ChunkPreviewRequest req) {
        String strategy = req.strategy() == null ? "HEADING" : req.strategy();
        List<ChunkSection> sections = new ArrayList<>();
        String summary;

        switch (strategy) {
            case "FIXED_LENGTH" -> {
                int size = req.fixedSize() == null ? 300 : req.fixedSize();
                int overlap = req.overlap() == null ? 20 : req.overlap();
                int total = 3200;
                int step = Math.max(50, size - overlap);
                int i = 1;
                for (int start = 0; start < total && i <= 40; start += step, i++) {
                    int end = Math.min(total, start + size);
                    sections.add(new ChunkSection("Chunk " + i, "chars " + start + "–" + end, end - start, (end - start) / 4));
                }
                summary = size + " chars, " + overlap + " overlap";
            }
            case "REGEX", "DELIMITER" -> {
                boolean keep = Boolean.TRUE.equals(req.keepDelimiter());
                String[] segs = {"Header block", "Section A", "Section B", "Section C", "Footer block"};
                for (int i = 0; i < segs.length; i++) {
                    sections.add(new ChunkSection("Segment " + (i + 1), segs[i] + (keep ? " (delimiter kept)" : ""), 640, 160));
                }
                summary = "/" + (req.regex() == null ? "" : req.regex()) + "/" + (keep ? " · keep delimiter" : "");
            }
            default -> {
                int level = req.headingLevel() == null ? 2 : req.headingLevel();
                String[][] base = {
                        {"Overview", "1"}, {"Registering a file source", "2"}, {"Connection settings", "3"},
                        {"Authentication", "4"}, {"Column mapping", "2"}, {"Balance extraction", "3"},
                        {"Debit / credit columns", "4"}, {"Scheduling", "2"}
                };
                String hint = "#".repeat(level);
                for (String[] s : base) {
                    int lvl = Integer.parseInt(s[1]);
                    if (lvl <= level) {
                        int chars = 820 - lvl * 90;
                        sections.add(new ChunkSection("#".repeat(lvl) + " " + s[0], "H" + lvl + " · split at " + hint, chars, chars / 4));
                    }
                }
                summary = "level H" + level + " (" + hint + ")";
            }
        }
        return new ChunkPreviewResult(strategy, summary, sections.size(), sections);
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private RuntimeProfile currentRuntime() {
        return runtimeRepo.findFirstByCurrentTrueOrderByVersionDesc()
                .orElseThrow(() -> new IllegalStateException("No runtime profile configured"));
    }

    private IndexProfile requireProfile(UUID id) {
        return indexRepo.findById(id).orElseThrow(() -> new NoSuchElementException("Index profile not found: " + id));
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

    private String orDefault(String v, String d) {
        return (v == null || v.isBlank()) ? d : v;
    }

    private int parseVersion(String v) {
        try { return Integer.parseInt(v.replaceAll("\\D", "")); } catch (Exception e) { return 1; }
    }

    private String prettify(String s) {
        String cleaned = s.replace("-", " ").replace("_", " ").trim();
        return cleaned.isEmpty() ? s : Character.toUpperCase(cleaned.charAt(0)) + cleaned.substring(1);
    }

    // ── Mapping ────────────────────────────────────────────────────────────────

    private RuntimeProfileDto toDto(RuntimeProfile p) {
        return new RuntimeProfileDto(
                p.getId().toString(), p.getVersion(), p.getTopK(), p.getSimilarityFloor(),
                p.isRerankEnabled(), p.getRerankModel(), p.getChatProvider(), p.getChatModel(), p.getChatBaseUrl(),
                p.getTemperature(), p.getMaxOutputTokens(), p.getTimeoutMs(), p.getContextWindow(),
                p.isSupportsTools(), p.isSupportsJsonSchema(), p.isSupportsStreaming(),
                p.getSystemPrompt(), p.getNoAnswerMessage(), p.isCitationsEnabled(),
                p.getHistoryDepth(), p.getRateLimitPerUser(), p.isDataResidencyLocalOnly(),
                p.getChangedBy(), fmt(p.getChangedAt()));
    }

    private ModelConfigDto toDto(AiModelConfig m) {
        return new ModelConfigDto(
                m.getId().toString(), 
                m.getModelType().name(), 
                m.getProvider().name(),  // Convert enum to string
                m.getName(),
                m.getBaseUrl(), 
                maskKey(m.getApiKey()),  // Mask API key in responses
                maskKey(m.getAwsAccessKey()),
                maskKey(m.getAwsSecretKey()),
                maskKey(m.getAwsSessionToken()),
                m.getAwsRegion(),
                m.getDimension(), 
                m.getBatchSize(),
                m.getTemperature(), 
                m.getMaxOutputTokens(), 
                m.getContextWindow(),
                m.getSupportsTools(), 
                m.getSupportsJsonSchema(), 
                m.getSupportsStreaming(),
                m.getTopN(), 
                m.isDefault(), 
                m.isActive(), 
                m.getCreatedBy(), 
                fmt(m.getCreatedAt()));
    }

    /** Mask sensitive keys for API responses - show presence but not value */
    private String maskKey(String key) {
        if (key == null || key.isBlank()) return null;
        if (key.length() <= 8) return "••••••••";
        return key.substring(0, 4) + "••••" + key.substring(key.length() - 4);
    }

    private IndexProfileDto toDto(IndexProfile p) {
        return new IndexProfileDto(
                p.getId().toString(), p.getName(), p.getStatus().name(),
                p.getEmbeddingProvider(), p.getEmbeddingModel(), p.getEmbeddingBaseUrl(),
                p.getDimension(), p.getBatchSize(), p.getChunkingStrategy(), p.getChunkingParams(),
                p.getVectorTable(), p.getChunkCount(), p.getCreatedBy(), fmt(p.getCreatedAt()), fmt(p.getPromotedAt()),
                fmt(p.getRetiredAt()));
    }
}
