package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Provider adapter for Anthropic Claude models via direct API.
 *
 * <p>Anthropic provides Claude models (Claude 4, Claude 3.7 Sonnet, etc.) via their API.
 * <b>Note:</b> Anthropic only provides chat models — no embedding models available.
 *
 * <p><b>Configuration:</b>
 * <ul>
 *   <li><b>apiKey</b>: Anthropic API key (required)</li>
 *   <li><b>name</b>: Model name (e.g., "claude-sonnet-4-20250514", "claude-opus-4-20250514")</li>
 *   <li><b>temperature</b>: (Optional) Generation temperature</li>
 *   <li><b>maxOutputTokens</b>: (Optional) Max tokens in response (default: 4096)</li>
 * </ul>
 *
 * <p><b>Note:</b> Requires `spring-ai-starter-model-anthropic` dependency.
 */
@Component
@Slf4j
public class AnthropicAdapter implements ProviderAdapter {

    private static final boolean ANTHROPIC_AVAILABLE = isAnthropicAvailable();

    private static boolean isAnthropicAvailable() {
        try {
            Class.forName("org.springframework.ai.anthropic.AnthropicChatModel");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    @Override
    public ModelProvider getProvider() {
        return ModelProvider.ANTHROPIC;
    }

    @Override
    public boolean supportsEmbeddingModel() {
        return false; // Anthropic does not offer embedding models
    }

    @Override
    public Optional<ChatModel> buildChatModel(AiModelConfig config) {
        validateConfig(config);

        if (!ANTHROPIC_AVAILABLE) {
            log.warn("Anthropic adapter: spring-ai-starter-model-anthropic dependency not available. " +
                    "Add it to build.gradle to enable Claude models.");
            return Optional.empty();
        }

        log.info("Building Anthropic Claude chat model: {}", config.getName());

        try {
            return buildAnthropicChatModelReflective(config);
        } catch (Exception e) {
            log.error("Failed to build Anthropic chat model: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    @Override
    public Optional<EmbeddingModel> buildEmbeddingModel(AiModelConfig config) {
        log.warn("Anthropic does not provide embedding models. Use Ollama, OpenAI, or Google for embeddings.");
        return Optional.empty();
    }

    @Override
    public void validateConfig(AiModelConfig config) {
        if (config.getName() == null || config.getName().isBlank()) {
            throw new IllegalArgumentException("Anthropic requires a model name (e.g., 'claude-sonnet-4-20250514')");
        }
        if (config.getApiKey() == null || config.getApiKey().isBlank()) {
            throw new IllegalArgumentException("Anthropic requires an API key from console.anthropic.com");
        }
    }

    // ── Model listing (for admin live model-search) ───────────────────────────

    private static final String MODELS_LIST_URL = "https://api.anthropic.com/v1/models";
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    @Override
    public boolean supportsModelListing() {
        return true;
    }

    /**
     * Lists Claude models via {@code GET /v1/models} with {@code x-api-key} and
     * {@code anthropic-version} headers. Response shape: {@code {"data":[{"id":"claude-...", ...}]}}.
     */
    @Override
    public List<String> listAvailableModels(AiModelConfig config) {
        var root = ModelListingHttp.getJson(MODELS_LIST_URL, h -> {
            h.set("x-api-key", config.getApiKey());
            h.set("anthropic-version", ANTHROPIC_VERSION);
        });
        return ModelListingHttp.extractArrayField(root, "data", "id");
    }

    @Override
    public String getConfigurationGuide() {
        return """
                **Anthropic Claude (Direct API)**
                
                Access Claude models directly through Anthropic's API.
                
                • **API Key**: Get from [Anthropic Console](https://console.anthropic.com/settings/keys)
                • **Model Name**: The Claude model to use
                • **Base URL**: Not required (uses default Anthropic endpoint)
                
                ⚠️ **Chat models only** — Anthropic does not offer embedding models.
                Use Ollama, OpenAI, or Google for embeddings.
                
                Popular models:
                - `claude-sonnet-4-20250514` (balanced)
                - `claude-opus-4-20250514` (most capable)
                - `claude-3-5-sonnet-20241022` (previous gen)
                
                Claude models support tool calling, extended thinking, and streaming.
                """;
    }

    // ── Reflective construction (avoids compile-time dependency) ───────────────

    @SuppressWarnings("unchecked")
    private Optional<ChatModel> buildAnthropicChatModelReflective(AiModelConfig config) throws Exception {
        // AnthropicChatOptions.builder().model(...).apiKey(...).maxTokens(...).build()
        Class<?> optionsClass = Class.forName("org.springframework.ai.anthropic.AnthropicChatOptions");
        Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
        
        optionsBuilder = optionsBuilder.getClass().getMethod("model", String.class)
                .invoke(optionsBuilder, config.getName());
        optionsBuilder = optionsBuilder.getClass().getMethod("apiKey", String.class)
                .invoke(optionsBuilder, config.getApiKey());
        
        if (config.getTemperature() != null) {
            optionsBuilder = optionsBuilder.getClass().getMethod("temperature", Double.class)
                    .invoke(optionsBuilder, config.getTemperature());
        }
        
        Integer maxTokens = config.getMaxOutputTokens() != null ? config.getMaxOutputTokens() : 4096;
        optionsBuilder = optionsBuilder.getClass().getMethod("maxTokens", Integer.class)
                .invoke(optionsBuilder, maxTokens);
        
        Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);
        
        // AnthropicChatModel.builder().options(options).build()
        Class<?> modelClass = Class.forName("org.springframework.ai.anthropic.AnthropicChatModel");
        Object modelBuilder = modelClass.getMethod("builder").invoke(null);
        modelBuilder = modelBuilder.getClass().getMethod("options", optionsClass)
                .invoke(modelBuilder, options);
        
        ChatModel model = (ChatModel) modelBuilder.getClass().getMethod("build").invoke(modelBuilder);
        return Optional.of(model);
    }
}
