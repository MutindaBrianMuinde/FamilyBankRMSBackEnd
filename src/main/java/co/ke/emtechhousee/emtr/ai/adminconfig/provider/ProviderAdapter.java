package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;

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
}
