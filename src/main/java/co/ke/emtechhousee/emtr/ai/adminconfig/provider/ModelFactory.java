package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Factory for building AI models from database configuration.
 *
 * <p>Delegates to provider-specific {@link ProviderAdapter} implementations and caches
 * built models by configuration signature to avoid rebuilding on every request.
 *
 * <p>Thread-safe: uses ConcurrentHashMap for caching.
 */
@Component
@Slf4j
public class ModelFactory {

    private final Map<ModelProvider, ProviderAdapter> adapters;

    /** Cache of built chat models keyed by config signature */
    private final Map<String, ChatModel> chatModelCache = new ConcurrentHashMap<>();

    /** Cache of built embedding models keyed by config signature */
    private final Map<String, EmbeddingModel> embeddingModelCache = new ConcurrentHashMap<>();

    public ModelFactory(List<ProviderAdapter> adapterList) {
        this.adapters = new EnumMap<>(ModelProvider.class);
        for (ProviderAdapter adapter : adapterList) {
            adapters.put(adapter.getProvider(), adapter);
            log.info("Registered provider adapter: {}", adapter.getProvider());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Chat Models
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Build or retrieve a cached ChatModel for the given configuration.
     *
     * @param config Model configuration from database
     * @return ChatModel instance
     * @throws IllegalArgumentException if provider is unknown or config invalid
     * @throws IllegalStateException if model cannot be built (e.g., missing dependency)
     */
    public ChatModel buildChatModel(AiModelConfig config) {
        String signature = chatSignature(config);

        return chatModelCache.computeIfAbsent(signature, sig -> {
            ProviderAdapter adapter = getAdapter(config.getProvider());

            if (!adapter.supportsChatModel()) {
                throw new IllegalStateException(
                        "Provider " + config.getProvider() + " does not support chat models");
            }

            return adapter.buildChatModel(config)
                    .orElseThrow(() -> new IllegalStateException(
                            "Failed to build chat model for " + config.getProvider() + "/" + config.getName() +
                                    ". Check logs for details and ensure required dependencies are available."));
        });
    }

    /**
     * Try to build a ChatModel, returning empty if not possible.
     */
    public Optional<ChatModel> tryBuildChatModel(AiModelConfig config) {
        try {
            return Optional.of(buildChatModel(config));
        } catch (Exception e) {
            log.warn("Could not build chat model {}/{}: {}", config.getProvider(), config.getName(), e.getMessage());
            return Optional.empty();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Embedding Models
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Build or retrieve a cached EmbeddingModel for the given configuration.
     *
     * @param config Model configuration from database
     * @return EmbeddingModel instance
     * @throws IllegalArgumentException if provider is unknown or config invalid
     * @throws IllegalStateException if model cannot be built
     */
    public EmbeddingModel buildEmbeddingModel(AiModelConfig config) {
        String signature = embeddingSignature(config);

        return embeddingModelCache.computeIfAbsent(signature, sig -> {
            ProviderAdapter adapter = getAdapter(config.getProvider());

            if (!adapter.supportsEmbeddingModel()) {
                throw new IllegalStateException(
                        "Provider " + config.getProvider() + " does not support embedding models. " +
                                adapter.getConfigurationGuide());
            }

            return adapter.buildEmbeddingModel(config)
                    .orElseThrow(() -> new IllegalStateException(
                            "Failed to build embedding model for " + config.getProvider() + "/" + config.getName() +
                                    ". Check logs for details and ensure required dependencies are available."));
        });
    }

    /**
     * Try to build an EmbeddingModel, returning empty if not possible.
     */
    public Optional<EmbeddingModel> tryBuildEmbeddingModel(AiModelConfig config) {
        try {
            return Optional.of(buildEmbeddingModel(config));
        } catch (Exception e) {
            log.warn("Could not build embedding model {}/{}: {}", config.getProvider(), config.getName(), e.getMessage());
            return Optional.empty();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Configuration Guide
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Get configuration guidance for a specific provider.
     */
    public String getConfigurationGuide(ModelProvider provider) {
        ProviderAdapter adapter = adapters.get(provider);
        return adapter != null ? adapter.getConfigurationGuide() : "Unknown provider: " + provider;
    }

    /**
     * Check if a provider supports chat models.
     */
    public boolean supportsChatModel(ModelProvider provider) {
        ProviderAdapter adapter = adapters.get(provider);
        return adapter != null && adapter.supportsChatModel();
    }

    /**
     * Check if a provider supports embedding models.
     */
    public boolean supportsEmbeddingModel(ModelProvider provider) {
        ProviderAdapter adapter = adapters.get(provider);
        return adapter != null && adapter.supportsEmbeddingModel();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Model Listing (admin live model-search)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Whether the given provider's adapter can enumerate available models.
     */
    public boolean supportsModelListing(ModelProvider provider) {
        ProviderAdapter adapter = adapters.get(provider);
        return adapter != null && adapter.supportsModelListing();
    }

    /**
     * Query the provider for its available model ids using the supplied (transient) config.
     * Propagates provider/network exceptions to the caller, which decides how to surface them.
     *
     * @throws IllegalArgumentException if the provider is unknown
     */
    public List<String> listAvailableModels(AiModelConfig config) {
        ProviderAdapter adapter = getAdapter(config.getProvider());
        return adapter.listAvailableModels(config);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Cache Management
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Invalidate cached model for a specific configuration.
     * Call this when a model config is updated in the database.
     */
    public void invalidateCache(AiModelConfig config) {
        chatModelCache.remove(chatSignature(config));
        embeddingModelCache.remove(embeddingSignature(config));
        log.debug("Invalidated model cache for {}/{}", config.getProvider(), config.getName());
    }

    /**
     * Clear all cached models. Use when rebuilding the entire model registry.
     */
    public void clearAllCaches() {
        chatModelCache.clear();
        embeddingModelCache.clear();
        log.info("Cleared all model caches");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private ProviderAdapter getAdapter(ModelProvider provider) {
        ProviderAdapter adapter = adapters.get(provider);
        if (adapter == null) {
            throw new IllegalArgumentException("Unknown provider: " + provider +
                    ". Supported providers: " + adapters.keySet());
        }
        return adapter;
    }

    /**
     * Generate cache key for chat models based on config that affects model behavior.
     */
    private String chatSignature(AiModelConfig config) {
        return String.join("|",
                String.valueOf(config.getProvider()),
                config.getName(),
                nullSafe(config.getBaseUrl()),
                nullSafe(config.getApiKey()),
                nullSafe(config.getAwsAccessKey()),
                nullSafe(config.getAwsRegion()),
                String.valueOf(config.getTemperature())
        );
    }

    /**
     * Generate cache key for embedding models.
     */
    private String embeddingSignature(AiModelConfig config) {
        return String.join("|",
                String.valueOf(config.getProvider()),
                config.getName(),
                nullSafe(config.getBaseUrl()),
                nullSafe(config.getApiKey()),
                nullSafe(config.getAwsAccessKey()),
                nullSafe(config.getAwsRegion()),
                String.valueOf(config.getDimension())
        );
    }

    private String nullSafe(String s) {
        return s == null ? "" : s;
    }
}
