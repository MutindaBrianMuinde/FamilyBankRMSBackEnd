package co.ke.emtechhousee.emtr.ai.adminconfig.resolver;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelType;
import co.ke.emtechhousee.emtr.ai.adminconfig.provider.ModelFactory;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiModelConfigRepository;
import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.StreamingChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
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
                         StreamingChatModel wiredChat,
                         EmbeddingModel wiredEmbedding,
                         VectorStore wiredVectorStore) {
        this.modelRepo = modelRepo;
        this.props = props;
        this.modelFactory = modelFactory;
        this.wiredChat = wiredChat;
        this.wiredEmbedding = wiredEmbedding;
        this.wiredVectorStore = wiredVectorStore;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Chat Model Resolution
    // ══════════════════════════════════════════════════════════════════════════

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
        log.warn("Resolved chat model does not support streaming, falling back to wired");
        return wiredChat;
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
        
        int wiredDim = props.getEmbedding().getDimension();
        if (def.getDimension() != null && def.getDimension() != wiredDim) {
            throw new IllegalStateException(String.format(
                    "Default embedding \"%s\" is %d-dim but the live index is %d-dim. " +
                    "Rebuild the vector_store table or update the embedding model dimension before ingesting.",
                    def.getName(), def.getDimension(), wiredDim));
        }
        
        return wiredVectorStore;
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
