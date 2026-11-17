package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.AiConfigDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProviderConverter;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelType;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfileBuildStatus;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RuntimeProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.provider.ModelFactory;
import co.ke.emtechhousee.emtr.ai.adminconfig.provider.ModelDefaults;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiConfigAuditRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiModelConfigRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RagProfileRepository;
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
    private final AiConfigAuditRepository auditRepo;
    private final AiModelConfigRepository modelRepo;
    private final RagProfileRepository ragProfileRepo;
    private final KbChunkRegistryRepository chunkRegistry;
    private final AiProperties aiProperties;
    private final ModelFactory modelFactory;
    private final ModelResolver modelResolver;
    private final ToolRetrievalService toolRetrievalService;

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

    // ── Model registry (LLM / EMBEDDING / RERANKER / OCR) ───────────────────────

    @Transactional(readOnly = true)
    public List<ModelConfigDto> listModels() {
        Set<UUID> activeIds = activeProfileModelIds();
        return modelRepo.findAllByOrderByModelTypeAscCreatedAtDesc().stream()
                .map(m -> toDto(m, activeIds.contains(m.getId())))
                .toList();
    }

    /** Ids of the models referenced by the currently running (active) RAG profile, if any. */
    private Set<UUID> activeProfileModelIds() {
        return ragProfileRepo.findFirstByActiveTrue()
                .map(p -> {
                    Set<UUID> ids = new HashSet<>();
                    if (p.getEmbeddingModelId() != null) ids.add(p.getEmbeddingModelId());
                    if (p.getLlmModelId() != null) ids.add(p.getLlmModelId());
                    if (p.isRerankEnabled() && p.getRerankModelId() != null) ids.add(p.getRerankModelId());
                    return ids;
                })
                .orElseGet(HashSet::new);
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
        // For LLMs, backfill provider/model-aware defaults for context window & max output tokens
        // when the admin left them blank, so conversation auto-compaction has a concrete budget to
        // work against. Admin-supplied values are always preserved.
        applyLlmContextDefaults(m);
        AiModelConfig saved = modelRepo.save(m);
        audit("Added model", type + " · " + saved.getProvider() + "/" + saved.getName());
        return toDto(saved);
    }

    /**
     * Fill in provider/model-aware {@code contextWindow}/{@code maxOutputTokens} defaults for an LLM
     * or OCR model when they were not supplied. Never overwrites a provided value.
     */
    private void applyLlmContextDefaults(AiModelConfig m) {
        if (m.getModelType() != ModelType.LLM && m.getModelType() != ModelType.OCR) return;
        if (m.getContextWindow() != null && m.getMaxOutputTokens() != null) return;
        ModelDefaults.ContextDefaults d = ModelDefaults.resolve(m.getProvider(), m.getName());
        if (m.getContextWindow() == null) {
            m.setContextWindow(d.contextWindow());
            log.info("Defaulted contextWindow={} for {} {}/{}", d.contextWindow(), m.getModelType(), m.getProvider(), m.getName());
        }
        if (m.getMaxOutputTokens() == null) {
            m.setMaxOutputTokens(d.maxOutputTokens());
            log.info("Defaulted maxOutputTokens={} for {} {}/{}", d.maxOutputTokens(), m.getModelType(), m.getProvider(), m.getName());
        }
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
        // When the default EMBEDDING model changes, the tool retrieval index must be rebuilt with
        // the new model/dimension (backfill on first-ever default; migrate on a swap). Defer to
        // after-commit so the new default row is visible to the reindex.
        if (saved.getModelType() == ModelType.EMBEDDING) {
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override public void afterCommit() {
                                toolRetrievalService.onDefaultEmbeddingModelChanged();
                            }
                        });
            } else {
                toolRetrievalService.onDefaultEmbeddingModelChanged();
            }
        }
        audit("Set default model", saved.getModelType() + " · " + saved.getProvider() + "/" + saved.getName());
        return toDto(saved);
    }

    private AiModelConfig apply(AiModelConfig m, ModelConfigRequest req) {
        m.setModelType(ModelType.valueOf(req.modelType()));
        m.setProvider(ModelProviderConverter.normalize(req.provider()));
        m.setName(req.name());
        m.setBaseUrl(req.baseUrl());
        // For credential fields: if the submitted value is blank or contains the mask character (•),
        // preserve the existing stored value. This prevents the masked display value from overwriting
        // the real secret when the UI sends back what it received from toDto().
        m.setApiKey(resolveSecret(req.apiKey(), m.getApiKey()));
        // AWS credentials (for BEDROCK provider)
        m.setAwsAccessKey(resolveSecret(req.awsAccessKey(), m.getAwsAccessKey()));
        m.setAwsSecretKey(resolveSecret(req.awsSecretKey(), m.getAwsSecretKey()));
        m.setAwsSessionToken(resolveSecret(req.awsSessionToken(), m.getAwsSessionToken()));
        m.setAwsRegion(req.awsRegion());
        // Model parameters
        m.setDimension(req.dimension());
        m.setBatchSize(req.batchSize());
        m.setUseBatchApi(req.useBatchApi());  // Gemini Batch API flag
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

        // Use the active RagProfile for overview
        Optional<RagProfile> activeProfile = ragProfileRepo.findFirstByActiveTrue();
        Optional<RagProfile> buildingProfile = ragProfileRepo.findAll().stream()
                .filter(p -> p.getBuildStatus() != null && p.getBuildStatus() == RagProfileBuildStatus.BUILDING)
                .findFirst();

        RuntimeProfile rt = currentRuntime();
        ProviderStatus chat = new ProviderStatus(
                orDefault(rt.getChatProvider(), aiProperties.getChat().getProvider()),
                orDefault(rt.getChatModel(), aiProperties.getChat().getModel()), true, 400);
        
        // Embedding info from active profile or fallback to properties
        String embedProvider = activeProfile.map(p -> {
            if (p.getEmbeddingModelId() != null) {
                return modelRepo.findById(p.getEmbeddingModelId())
                        .map(m -> m.getProvider().name())
                        .orElse(aiProperties.getEmbedding().getProvider());
            }
            return aiProperties.getEmbedding().getProvider();
        }).orElse(aiProperties.getEmbedding().getProvider());
        
        String embedModel = activeProfile.map(RagProfile::getEmbeddingModelName)
                .orElse(aiProperties.getEmbedding().getModel());
        
        ProviderStatus embed = new ProviderStatus(embedProvider, embedModel, true, 230);

        return new OverviewDto(
                activeProfile.map(RagProfile::getName).orElse("No active profile"),
                activeProfile.map(p -> p.getBuildStatus() != null ? p.getBuildStatus().name() : "READY").orElse("NONE"),
                chunkCount, docCount, lastIngestion,
                0, 0.0, chat, embed,
                buildingProfile.isPresent(),
                buildingProfile.map(RagProfile::getName).orElse(null),
                buildingProfile.isPresent() ? 50 : 0);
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

        // When editing an existing model, the frontend only ever holds a MASKED copy of the
        // stored secrets (see maskKey/toDto). If the submitted key is masked or blank and we were
        // given the model id, resolve the real stored credentials so the test uses the actual key
        // rather than the mask. Real secrets are never sent back to the client.
        AiModelConfig stored = null;
        if (req.id() != null && !req.id().isBlank()) {
            try {
                stored = modelRepo.findById(UUID.fromString(req.id())).orElse(null);
            } catch (IllegalArgumentException ignored) {
                // malformed id — fall through and use whatever the request supplied
            }
        }
        String apiKey          = resolveSecret(req.apiKey(),          stored == null ? null : stored.getApiKey());
        String awsAccessKey    = resolveSecret(req.awsAccessKey(),    stored == null ? null : stored.getAwsAccessKey());
        String awsSecretKey    = resolveSecret(req.awsSecretKey(),    stored == null ? null : stored.getAwsSecretKey());
        String awsSessionToken = resolveSecret(req.awsSessionToken(), stored == null ? null : stored.getAwsSessionToken());

        // Build a transient config from the request (never persisted) so the test uses the
        // exact provider/model/credentials the admin is about to save.
        AiModelConfig cfg;
        try {
            cfg = AiModelConfig.builder()
                    .provider(ModelProviderConverter.normalize(req.provider()))
                    .name(req.model())
                    .baseUrl(req.baseUrl())
                    .apiKey(apiKey)
                    .awsAccessKey(awsAccessKey)
                    .awsSecretKey(awsSecretKey)
                    .awsSessionToken(awsSessionToken)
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
        boolean ocr = "ocr".equalsIgnoreCase(req.type());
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
                // chat, reranker and OCR are validated via a chat-style reachability call
                cfg.setModelType(ocr ? ModelType.OCR : ModelType.LLM);
                ChatModel model = modelFactory.buildChatModel(cfg);
                // For Ollama, pin the model on the prompt options as well: prompt-level options
                // override the model defaults, and an unset model surfaces as Ollama's
                // 400 "model is required" rather than a useful test result.
                String reply = null;
                if (cfg.getProvider() == ModelProvider.OLLAMA) {
                    var pingResponse = model.call(new org.springframework.ai.chat.prompt.Prompt("ping",
                            org.springframework.ai.ollama.api.OllamaChatOptions.builder()
                                    .model(cfg.getName())
                                    .numPredict(16)
                                    .build()));
                    if (pingResponse != null && pingResponse.getResult() != null
                            && pingResponse.getResult().getOutput() != null) {
                        reply = pingResponse.getResult().getOutput().getText();
                    }
                } else {
                    reply = model.call("ping");
                }
                String label = ocr ? "OCR model reachable" : "Chat model reachable";
                return new TestConnectionResult(true, elapsed(start), null,
                        label + (reply != null && !reply.isBlank() ? " — responded." : "."));
            }
        } catch (Exception e) {
            log.warn("Test connection failed for {}/{}: {}", req.provider(), req.model(), e.getMessage());
            return new TestConnectionResult(false, elapsed(start), null, rootMessage(e));
        }
    }

    private int elapsed(long start) {
        return (int) (System.currentTimeMillis() - start);
    }

    // ── Live model search (admin model form) ───────────────────────────────────

    /** Max substring suggestions returned to the UI. */
    private static final int MAX_SUGGESTIONS = 8;

    /**
     * Short-TTL cache of provider model lists so rapid keystrokes (even with client debounce)
     * don't repeatedly hit the provider. Keyed by provider + baseUrl + api-key hash so different
     * credentials/endpoints don't collide. Entries expire quickly since the list is only needed
     * during an editing session.
     */
    private final com.github.benmanes.caffeine.cache.Cache<String, List<String>> modelListCache =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                    .maximumSize(200)
                    .expireAfterWrite(java.time.Duration.ofSeconds(60))
                    .build();

    /**
     * Live model search for the admin model form. Resolves masked secrets (same as
     * {@link #testConnection}), asks the provider adapter for its available models (cached
     * briefly), and reports whether the typed query exists plus near-match suggestions.
     *
     * <p>Never throws on provider/network failure — those collapse into a {@code supported=false}
     * result so a keystroke can't 500. Callers (the UI) treat that as "couldn't verify".
     */
    public ModelSearchResult searchModels(ModelSearchRequest req) {
        String query = req.query() == null ? "" : req.query().strip();
        if (query.isEmpty()) {
            return new ModelSearchResult(false, false, null, List.of(), "Type a model name to search.", null);
        }

        ModelProvider provider;
        try {
            provider = ModelProviderConverter.normalize(req.provider());
        } catch (Exception e) {
            return new ModelSearchResult(false, false, null, List.of(), "Unknown provider.", null);
        }

        if (!modelFactory.supportsModelListing(provider)) {
            return new ModelSearchResult(false, false, null, List.of(),
                    "Live search isn't available for this provider.", null);
        }

        // Resolve masked/blank secrets against the stored model (if an id was supplied).
        AiModelConfig stored = null;
        if (req.id() != null && !req.id().isBlank()) {
            try {
                stored = modelRepo.findById(UUID.fromString(req.id())).orElse(null);
            } catch (IllegalArgumentException ignored) {
                // malformed id — fall through to request-supplied values
            }
        }
        String apiKey          = resolveSecret(req.apiKey(),          stored == null ? null : stored.getApiKey());
        String awsAccessKey    = resolveSecret(req.awsAccessKey(),    stored == null ? null : stored.getAwsAccessKey());
        String awsSecretKey    = resolveSecret(req.awsSecretKey(),    stored == null ? null : stored.getAwsSecretKey());
        String awsSessionToken = resolveSecret(req.awsSessionToken(), stored == null ? null : stored.getAwsSessionToken());

        AiModelConfig cfg;
        try {
            cfg = AiModelConfig.builder()
                    .provider(provider)
                    .name(query)
                    .baseUrl(req.baseUrl())
                    .apiKey(apiKey)
                    .awsAccessKey(awsAccessKey)
                    .awsSecretKey(awsSecretKey)
                    .awsSessionToken(awsSessionToken)
                    .awsRegion(req.awsRegion())
                    .build();
        } catch (Exception e) {
            return new ModelSearchResult(false, false, null, List.of(), "Invalid configuration.", null);
        }

        List<String> available;
        try {
            String cacheKey = provider + "|" + nullSafe(req.baseUrl()) + "|" + Integer.toHexString(nullSafe(apiKey).hashCode());
            available = modelListCache.get(cacheKey, k -> modelFactory.listAvailableModels(cfg));
        } catch (Exception e) {
            String full = rootMessage(e);
            log.debug("Model listing failed for {}: {}", provider, full);
            // Surface the HTTP status (e.g. "401 Unauthorized") inline so a bad API key is
            // distinguishable from a true connectivity failure. The full provider error is
            // carried in fullMessage for the UI's hover tooltip.
            String statusPart = httpStatusPart(full);
            String inline = statusPart != null
                    ? provider + ": " + statusPart
                    : "Couldn't reach " + provider + " to verify models.";
            return new ModelSearchResult(false, false, null, List.of(), inline, full);
        }

        if (available == null || available.isEmpty()) {
            return new ModelSearchResult(true, false, null, List.of(),
                    "No models returned by the provider.", null);
        }

        return matchModels(available, query);
    }

    /**
     * Pure matching logic (no I/O) — exact (case-insensitive) match + substring suggestions.
     * Package-private and static so it can be unit-tested directly.
     */
    static ModelSearchResult matchModels(List<String> available, String query) {
        String q = query.strip().toLowerCase();

        String exact = available.stream()
                .filter(m -> m.equalsIgnoreCase(query.strip()))
                .findFirst()
                .orElse(null);

        List<String> suggestions = available.stream()
                .filter(m -> m.toLowerCase().contains(q))
                .distinct()
                .limit(MAX_SUGGESTIONS)
                .collect(Collectors.toList());

        if (exact != null) {
            return new ModelSearchResult(true, true, exact, suggestions,
                    "\"" + exact + "\" is available.", null);
        }
        if (!suggestions.isEmpty()) {
            return new ModelSearchResult(true, false, null, suggestions,
                    "Not found. Did you mean one of these?", null);
        }
        return new ModelSearchResult(true, false, null, List.of(),
                "No matching model for \"" + query.strip() + "\".", null);
    }

    private String nullSafe(String s) {
        return s == null ? "" : s;
    }

    /**
     * Extract the leading HTTP status token (e.g. "401 Unauthorized") from a provider error
     * message so it can be shown inline. Returns null when no such status is present — the
     * caller treats that as a genuine connectivity failure ("couldn't reach …").
     */
    private String httpStatusPart(String msg) {
        if (msg == null) {
            return null;
        }
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("(\\d{3})\\s+([A-Za-z][A-Za-z ]+?)(?=[:\\s\"{]|$)")
                        .matcher(msg);
        if (m.find()) {
            return m.group(1) + " " + m.group(2).trim();
        }
        return null;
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
        return toDto(m, activeProfileModelIds().contains(m.getId()));
    }

    private ModelConfigDto toDto(AiModelConfig m, boolean activeInRunningProfile) {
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
                m.getUseBatchApi(),  // Gemini Batch API flag for embeddings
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
                fmt(m.getCreatedAt()),
                activeInRunningProfile);
    }

    /** Mask sensitive keys for API responses - show presence but not value */
    private String maskKey(String key) {
        if (key == null || key.isBlank()) return null;
        if (key.length() <= 8) return "••••••••";
        return key.substring(0, 4) + "••••" + key.substring(key.length() - 4);
    }

    /**
     * Resolve a secret for use in a test/build: if the value submitted from the client is blank or
     * masked (contains the bullet char used by {@link #maskKey}), fall back to the real stored
     * value. This lets "Test connection" work on an existing model without the client ever holding
     * the plaintext key.
     */
    private String resolveSecret(String submitted, String stored) {
        boolean masked = submitted != null && submitted.indexOf('\u2022') >= 0; // '•'
        if (submitted == null || submitted.isBlank() || masked) {
            return stored;
        }
        return submitted;
    }

}
