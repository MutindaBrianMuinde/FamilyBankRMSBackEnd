package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.List;
import java.util.Optional;

/**
 * Provider adapter interface for building AI models from database configuration.
 *
 * <p>Each implementation handles a specific provider (Ollama, Google, OpenAI, etc.)
 * and knows how to construct the appropriate Spring AI model instances from
 * {@link AiModelConfig} settings.
 *
 * <p>This enables true runtime model switching without changing application code
 * or configuration files — the admin UI configures models, and the adapters
 * build them on demand.
 *
 * @see ModelProvider
 */
public interface ProviderAdapter {

    /**
     * Returns the provider this adapter handles.
     */
    ModelProvider getProvider();

    /**
     * Build a ChatModel from the given configuration.
     *
     * @param config Model configuration from database
     * @return ChatModel instance, or empty if this provider doesn't support chat
     * @throws IllegalArgumentException if required config fields are missing
     */
    Optional<ChatModel> buildChatModel(AiModelConfig config);

    /**
     * Build an EmbeddingModel from the given configuration.
     *
     * @param config Model configuration from database
     * @return EmbeddingModel instance, or empty if this provider doesn't support embeddings
     * @throws IllegalArgumentException if required config fields are missing
     */
    Optional<EmbeddingModel> buildEmbeddingModel(AiModelConfig config);

    /**
     * Check if this adapter supports chat models.
     */
    default boolean supportsChatModel() {
        return true;
    }

    /**
     * Check if this adapter supports embedding models.
     */
    default boolean supportsEmbeddingModel() {
        return true;
    }

    /**
     * Validate that required configuration fields are present.
     *
     * @param config Model configuration to validate
     * @throws IllegalArgumentException with descriptive message if validation fails
     */
    void validateConfig(AiModelConfig config);

    /**
     * Get a human-readable description of what configuration this provider needs.
     * Used for error messages and UI guidance.
     */
    String getConfigurationGuide();

    /**
     * Whether this adapter can query the provider for its list of available models.
     * Adapters that return {@code true} must implement {@link #listAvailableModels(AiModelConfig)}.
     *
     * <p>Defaults to {@code false} so providers without a model-listing endpoint (or not yet
     * wired, e.g. Bedrock) are safely treated as "unknown" by the model-search feature.
     */
    default boolean supportsModelListing() {
        return false;
    }

    /**
     * Query the provider for the list of available model identifiers.
     *
     * <p>Used by the admin UI's live model-search to tell the user whether the model name they
     * are typing actually exists for the selected provider. Implementations should use the
     * credentials/baseUrl on {@code config}, apply a short network timeout, and return the raw
     * provider model IDs (callers handle normalization/matching).
     *
     * @param config transient config carrying provider, baseUrl and credentials
     * @return list of model identifiers; empty if listing is unsupported or yields nothing
     * @throws RuntimeException if the provider call fails (auth/network) — the caller converts
     *         this into a non-fatal "could not verify" result
     */
    default List<String> listAvailableModels(AiModelConfig config) {
        return List.of();
    }
}
