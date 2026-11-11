package co.ke.emtechhousee.emtr.ai.adminconfig.resolver;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelType;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.provider.ModelFactory;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiModelConfigRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RagProfileRepository;
import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.StreamingChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.Optional;

/**
 * The single authority that resolves AI models from the database registry.
 *
 * <p>This class implements a <b>registry-based</b> model resolution pattern: models
 * are configured in the database by admins, and this resolver builds live clients
 * from those configurations using the {@link ModelFactory}.
 *
 * <h3>Chat Models</h3>
 * Chat models are resolved dynamically: when the default LLM in the registry changes,
 * the next call to {@link #chat()} returns a client built from the new configuration.
 * Models are cached by configuration signature and rebuilt when settings change.
 *
 * <h3>Embedding Models</h3>
 * Embedding models are <em>build-and-swap</em>: changing the embedding model invalidates
 * all stored vectors, so this resolver <b>gates ingestion</b> rather than silently
 * switching models. Use {@link #embeddingModel()} for RAG query-time embedding.
 *
 * <h3>Fallback Behavior</h3>
 * If no default model is configured in the database, the resolver falls back to the
 * Spring-wired beans from application.yml (the "bootstrap" models).
 *
 * <h3>Provider Support</h3>
 * Supported providers: OLLAMA, GOOGLE, OPENAI, ANTHROPIC, BEDROCK, AZURE_OPENAI.
 * Each provider has an adapter that knows how to build models from configuration.
 */
@Service
@Slf4j
public class ModelResolver {

    private final AiModelConfigRepository modelRepo;
    private final AiProperties props;
    private final ModelFactory modelFactory;
    private final RagProfileRepository profileRepo;
    private final VectorStoreResolver vectorStoreResolver;

    // Fallback beans wired from application.yml profiles
    private final StreamingChatModel wiredChat;
    private final EmbeddingModel wiredEmbedding;
    private final VectorStore wiredVectorStore;

    // Cache for resolved models (invalidated when config signature changes)
    private volatile String chatSignature;
    private volatile ChatModel chatCache;
    private volatile String embeddingSignature;
    private volatile EmbeddingModel embeddingCache;

    public ModelResolver(AiModelConfigRepository modelRepo, 
                         AiProperties props,
                         ModelFactory modelFactory,
                         RagProfileRepository profileRepo,
                         VectorStoreResolver vectorStoreResolver,
                         ObjectProvider<StreamingChatModel> wiredChatProvider,
                         ObjectProvider<EmbeddingModel> wiredEmbeddingProvider,
                         VectorStore wiredVectorStore) {
        this.modelRepo = modelRepo;
        this.props = props;
        this.modelFactory = modelFactory;
        this.profileRepo = profileRepo;
        this.vectorStoreResolver = vectorStoreResolver;
        // Pick any available StreamingChatModel. If multiple are autoconfigured (ambiguous),
        // getIfUnique() returns null and we'll rely on registry-based resolution.
        this.wiredChat = wiredChatProvider.getIfUnique();
        // Same pattern for EmbeddingModel - with multiple providers enabled (Ollama, Google, etc.),
        // there may be multiple embedding beans. Prefer registry-based resolution.
        this.wiredEmbedding = wiredEmbeddingProvider.getIfUnique();
        this.wiredVectorStore = wiredVectorStore;
        if (this.wiredChat == null) {
            log.info("No unique StreamingChatModel bean available (multiple or none); " +
                     "registry-based chat will be required");
        }
        if (this.wiredEmbedding == null) {
            log.info("No unique EmbeddingModel bean available (multiple or none); " +
                     "registry-based embedding will be required");
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Chat Model Resolution
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Resolve the orchestrator chat model from the active RAG profile.
     *
     * <p>The orchestrator LLM is the fast/cheap model used for the routing/classification
     * step (Phase 2). Falls back to the Brain LLM if no orchestrator is configured.
     *
     * @return ChatModel for routing/classification
     * @throws IllegalStateException if no model can be resolved
     */
    public ChatModel orchestratorChat() {
        RagProfile active = profileRepo.findFirstByActiveTrue().orElse(null);
        
        if (active != null && active.getOrchestratorLlmModelId() != null) {
            AiModelConfig orchestrator = modelRepo.findById(active.getOrchestratorLlmModelId())
                    .orElse(null);
            if (orchestrator != null) {
                return buildChatModel(orchestrator, "orchestrator");
            }
            log.warn("Orchestrator LLM ID {} not found in registry, falling back to Brain LLM",
                    active.getOrchestratorLlmModelId());
        }
        
        // Fallback to Brain LLM (which falls back to default LLM)
        log.debug("No orchestrator LLM configured, using Brain LLM for routing");
        return chat();
    }

    /**
     * Resolve the Brain chat model from the active RAG profile.
     *
     * <p>The Brain LLM is used for planning, disambiguation, and error-recovery
     * in the agentic tooling layer, as well as RAG answering. Falls back to the
     * default LLM if no Brain is configured on the active profile.
     *
     * @return ChatModel for planning and answering
     */
    public ChatModel brainChat() {
        RagProfile active = profileRepo.findFirstByActiveTrue().orElse(null);
        
        if (active != null && active.getLlmModelId() != null) {
            AiModelConfig brain = modelRepo.findById(active.getLlmModelId())
                    .orElse(null);
            if (brain != null) {
                return buildChatModel(brain, "brain");
            }
            log.warn("Brain LLM ID {} not found in registry, falling back to default LLM",
                    active.getLlmModelId());
        }
        
        // Fallback to default LLM
        return chat();
    }

    /**
     * Resolve the active Brain LLM's raw config (provider, name, etc.), or null if none is set.
     * Used by callers that need to inspect capability (e.g. multimodal/vision) rather than call it.
     */
    public AiModelConfig brainModelConfig() {
        RagProfile active = profileRepo.findFirstByActiveTrue().orElse(null);
        if (active != null && active.getLlmModelId() != null) {
            return modelRepo.findById(active.getLlmModelId()).orElse(null);
        }
        return defaultOf(ModelType.LLM);
    }

    /**
     * Resolve a chat model by its registry id (e.g. an {@code LlmNodeConfig.modelId} override),
     * falling back to the profile's Brain LLM when the id is blank or not found/buildable. Used by
     * the composite execution engine so a resolver node can honor a per-node model override.
     */
    public ChatModel chatByIdOrBrain(String modelId) {
        if (modelId != null && !modelId.isBlank()) {
            try {
                java.util.UUID id = java.util.UUID.fromString(modelId.trim());
                AiModelConfig cfg = modelRepo.findById(id).orElse(null);
                if (cfg != null) {
                    Optional<ChatModel> built = modelFactory.tryBuildChatModel(cfg);
                    if (built.isPresent()) {
                        log.info("Resolver using node model override: {}/{}", cfg.getProvider(), cfg.getName());
                        return built.get();
                    }
                    log.warn("Resolver model override {}/{} could not be built — falling back to Brain LLM",
                            cfg.getProvider(), cfg.getName());
                } else {
                    log.warn("Resolver model override id '{}' not found — falling back to Brain LLM", modelId);
                }
            } catch (IllegalArgumentException badUuid) {
                log.warn("Resolver model override '{}' is not a valid model id — falling back to Brain LLM", modelId);
            }
        }
        return brainChat();
    }

    /**
     * Build a chat model from config, with caching by signature.
     */
    private ChatModel buildChatModel(AiModelConfig config, String role) {
        String sig = signature(config);
        
        // Check cache (simple single-entry cache per role for now)
        // In a more sophisticated implementation, we'd use a multi-entry cache
        if (sig.equals(chatSignature) && chatCache != null) {
            return chatCache;
        }

        Optional<ChatModel> built = modelFactory.tryBuildChatModel(config);
        
        if (built.isPresent()) {
            // Only cache the primary chat model (default LLM path)
            // Orchestrator/Brain models are resolved per-call for now
            log.info("Resolved {} chat model from registry: {}/{} (base {})", 
                    role, config.getProvider(), config.getName(), config.getBaseUrl());
            return built.get();
        }

        throw new IllegalStateException(String.format(
                "Could not build %s chat model %s/%s from registry",
                role, config.getProvider(), config.getName()));
    }

    /**
     * Resolve the default chat model from the registry.
     *
     * <p>Falls back to the Spring-wired chat model if no default is configured.
     *
     * @return ChatModel for RAG generation
     */
    public ChatModel chat() {
        AiModelConfig def = defaultOf(ModelType.LLM);
        
        if (def == null) {
            log.debug("No default LLM configured in registry, using wired chat model");
            if (wiredChat == null) {
                throw new IllegalStateException(
                        "No default LLM configured and no fallback StreamingChatModel available. " +
                        "Configure a default LLM in the admin UI.");
            }
            return (ChatModel) wiredChat;
        }

        String sig = signature(def);
        ChatModel cached = chatCache;
        
        if (sig.equals(chatSignature) && cached != null) {
            return cached;
        }

        // Build from registry config
        Optional<ChatModel> built = modelFactory.tryBuildChatModel(def);
        
        if (built.isPresent()) {
            this.chatCache = built.get();
            this.chatSignature = sig;
            log.info("Resolved chat model from registry: {}/{} (base {})", 
                    def.getProvider(), def.getName(), def.getBaseUrl());
            return built.get();
        }

        // Fallback to wired
        log.warn("Could not build chat model {}/{}, falling back to wired model", 
                def.getProvider(), def.getName());
        if (wiredChat == null) {
            throw new IllegalStateException(
                    "Could not build chat model from registry and no fallback available.");
        }
        return (ChatModel) wiredChat;
    }

    /**
     * Resolve chat model as StreamingChatModel if supported.
     */
    public StreamingChatModel streamingChat() {
        ChatModel chat = chat();
        if (chat instanceof StreamingChatModel streaming) {
            return streaming;
        }
        if (wiredChat != null) {
            log.warn("Resolved chat model does not support streaming, falling back to wired");
            return wiredChat;
        }
        throw new IllegalStateException(
                "Resolved chat model does not support streaming and no fallback available.");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Embedding Model Resolution
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Resolve the default embedding model from the registry.
     *
     * <p>Falls back to the Spring-wired embedding model if no default is configured.
     *
     * @return EmbeddingModel for query-time embedding
     */
    public EmbeddingModel embeddingModel() {
        AiModelConfig def = defaultOf(ModelType.EMBEDDING);
        
        if (def == null) {
            log.debug("No default embedding model configured in registry, using wired embedding model");
            if (wiredEmbedding == null) {
                throw new IllegalStateException(
                        "No default embedding model configured and no fallback EmbeddingModel available. " +
                        "Configure a default embedding model in the admin UI.");
            }
            return wiredEmbedding;
        }

        String sig = signature(def);
        EmbeddingModel cached = embeddingCache;
        
        if (sig.equals(embeddingSignature) && cached != null) {
            return cached;
        }

        // Build from registry config
        Optional<EmbeddingModel> built = modelFactory.tryBuildEmbeddingModel(def);
        
        if (built.isPresent()) {
            this.embeddingCache = built.get();
            this.embeddingSignature = sig;
            log.info("Resolved embedding model from registry: {}/{}", 
                    def.getProvider(), def.getName());
            return built.get();
        }

        // Fallback to wired
        log.warn("Could not build embedding model {}/{}, falling back to wired model", 
                def.getProvider(), def.getName());
        if (wiredEmbedding == null) {
            throw new IllegalStateException(
                    "Could not build embedding model from registry and no fallback available.");
        }
        return wiredEmbedding;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Ingestion Gating
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns the vector store to ingest into, after enforcing that a default embedding
     * model is configured and compatible with the live index.
     *
     * <p>Throws {@link IllegalStateException} with an admin-facing message if:
     * <ul>
     *   <li>No default embedding model is configured</li>
     *   <li>The configured dimension doesn't match the live index dimension</li>
     * </ul>
     */
    public VectorStore ingestionVectorStore() {
        AiModelConfig def = defaultOf(ModelType.EMBEDDING);

        if (def == null) {
            throw new IllegalStateException(
                    "No default embedding model configured. Add one under Models → Embedding and set it as the default before ingesting.");
        }

        RagProfile active = profileRepo.findFirstByActiveTrue().orElse(null);
        if (active == null) {
            throw new IllegalStateException(
                    "No active RAG profile. Build & activate a profile before ingesting.");
        }

        // The profile's embedding model must match the current default embedding model — otherwise
        // the profile's vectors were built with a different model and ingesting now would mix
        // incompatible vectors. Re-activate the profile (which migrates) to reconcile.
        if (active.getEmbeddingModelName() != null
                && !active.getEmbeddingModelName().equals(def.getName())) {
            throw new IllegalStateException(String.format(
                    "Active profile \"%s\" was built with embedding \"%s\" but the default embedding is now \"%s\". "
                    + "Re-activate the profile to migrate before ingesting.",
                    active.getName(), active.getEmbeddingModelName(), def.getName()));
        }

        // Resolve the dimension the profile serves at. Prefer the profile's recorded dimension;
        // fall back to the model config's dimension (first ingest after a simple swap).
        Integer profileDim = active.getEmbeddingDimension();
        Integer modelDim = def.getDimension();
        int dimension;
        if (profileDim != null) {
            if (modelDim != null && !modelDim.equals(profileDim)) {
                throw new IllegalStateException(String.format(
                        "Default embedding \"%s\" is %d-dim but the active profile \"%s\" was built at %d-dim. "
                        + "Re-activate the profile to migrate before ingesting.",
                        def.getName(), modelDim, active.getName(), profileDim));
            }
            dimension = profileDim;
        } else if (modelDim != null) {
            dimension = modelDim;
        } else {
            throw new IllegalStateException(
                    "Embedding dimension is not configured for \"" + def.getName() + "\".");
        }

        String table = (active.getVectorTable() == null || active.getVectorTable().isBlank())
                ? "vector_store" : active.getVectorTable();

        return vectorStoreResolver.resolve(table, dimension, def);
    }

    /**
     * The vector store the active profile is serving from — used by both ingestion and query so
     * they always read/write the same table at the same dimension. Falls back to the boot-wired
     * store only if there is no active profile (e.g. very early boot before seeding).
     */
    public VectorStore activeVectorStore() {
        AiModelConfig def = defaultOf(ModelType.EMBEDDING);
        RagProfile active = profileRepo.findFirstByActiveTrue().orElse(null);
        if (def == null || active == null) {
            return wiredVectorStore;
        }
        int dimension = active.getEmbeddingDimension() != null
                ? active.getEmbeddingDimension()
                : (def.getDimension() != null ? def.getDimension() : props.getEmbedding().getDimension());
        String table = (active.getVectorTable() == null || active.getVectorTable().isBlank())
                ? "vector_store" : active.getVectorTable();
        return vectorStoreResolver.resolve(table, dimension, def);
    }

    /**
     * Get the embedding model to use for ingestion.
     * This resolves from registry but validates dimension compatibility.
     */
    public EmbeddingModel ingestionEmbeddingModel() {
        // First validate via ingestionVectorStore()
        ingestionVectorStore();
        // Then return the resolved model
        return embeddingModel();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Metadata Accessors
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * The default embedding model name governing the pipeline, or {@code null} if none.
     */
    public String defaultEmbeddingName() {
        AiModelConfig def = defaultOf(ModelType.EMBEDDING);
        return def == null ? null : def.getName();
    }

    /**
     * The default chat model name, or {@code null} if none.
     */
    public String defaultChatName() {
        AiModelConfig def = defaultOf(ModelType.LLM);
        return def == null ? null : def.getName();
    }

    /**
     * Get the full default embedding config, or empty if none.
     */
    public Optional<AiModelConfig> defaultEmbeddingConfig() {
        return Optional.ofNullable(defaultOf(ModelType.EMBEDDING));
    }

    /**
     * Get the full default chat config, or empty if none.
     */
    public Optional<AiModelConfig> defaultChatConfig() {
        return Optional.ofNullable(defaultOf(ModelType.LLM));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // OCR Model Resolution
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Resolve the default OCR model as a chat model. OCR models are vision-capable chat
     * models (e.g. llava, qwen2.5-vl, gemini-2.5-flash) that read scanned documents and
     * images; callers send the file as media.
     *
     * @throws IllegalStateException if no default OCR model is configured
     */
    public ChatModel ocr() {
        AiModelConfig def = defaultOf(ModelType.OCR);
        if (def == null) {
            throw new IllegalStateException(
                    "No default OCR model configured. Add one under AI Assistant → Models → OCR.");
        }
        return modelFactory.tryBuildChatModel(def).orElseThrow(() -> new IllegalStateException(
                "Could not build OCR model " + def.getProvider() + "/" + def.getName()
                        + ". Check the provider settings and logs."));
    }

    /**
     * The default OCR model config, or empty if none.
     */
    public Optional<AiModelConfig> defaultOcrConfig() {
        return Optional.ofNullable(defaultOf(ModelType.OCR));
    }

    /**
     * The default OCR model name, or {@code null} if none.
     */
    public String defaultOcrName() {
        AiModelConfig def = defaultOf(ModelType.OCR);
        return def == null ? null : def.getName();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Cache Management
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Invalidate local caches. Call when model configs are updated.
     */
    public void invalidateCaches() {
        this.chatCache = null;
        this.chatSignature = null;
        this.embeddingCache = null;
        this.embeddingSignature = null;
        log.debug("Invalidated ModelResolver caches");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private AiModelConfig defaultOf(ModelType type) {
        return modelRepo.findByModelType(type).stream()
                .filter(AiModelConfig::isDefault)
                .max(Comparator.comparing(AiModelConfig::getCreatedAt, 
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
    }

    private String signature(AiModelConfig def) {
        return def.getProvider() + "|" + def.getName() + "|" + 
               (def.getBaseUrl() != null ? def.getBaseUrl() : "") + "|" +
               (def.getApiKey() != null ? def.getApiKey().hashCode() : "") + "|" +
               def.getTemperature() + "|" + def.getDimension();
    }
}
