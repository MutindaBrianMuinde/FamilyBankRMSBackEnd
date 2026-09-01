package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Provider adapter for OpenAI models and OpenAI-compatible servers.
 *
 * <p>This adapter supports:
 * <ul>
 *   <li>Official OpenAI API (GPT-4o, GPT-5, text-embedding-3-small, etc.)</li>
 *   <li>OpenAI-compatible servers (vLLM, LMStudio, Ollama's OpenAI endpoint)</li>
 * </ul>
 *
 * <p><b>Configuration:</b>
 * <ul>
 *   <li><b>apiKey</b>: OpenAI API key (required)</li>
 *   <li><b>name</b>: Model name (e.g., "gpt-4o", "text-embedding-3-small")</li>
 *   <li><b>baseUrl</b>: (Optional) Custom endpoint for compatible servers</li>
 *   <li><b>temperature</b>: (Optional) Generation temperature for chat models</li>
 * </ul>
 *
 * <p><b>Note:</b> Requires `spring-ai-starter-model-openai` dependency.
 */
@Component
@Slf4j
public class OpenAiAdapter implements ProviderAdapter {

    private static final boolean OPENAI_AVAILABLE = isOpenAiAvailable();

    private static boolean isOpenAiAvailable() {
        try {
            Class.forName("org.springframework.ai.openai.OpenAiChatModel");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    @Override
    public ModelProvider getProvider() {
        return ModelProvider.OPENAI;
    }

    @Override
    public Optional<ChatModel> buildChatModel(AiModelConfig config) {
        validateConfig(config);

        if (!OPENAI_AVAILABLE) {
            log.warn("OpenAI adapter: spring-ai-starter-model-openai dependency not available. " +
                    "Add it to build.gradle to enable OpenAI models.");
            return Optional.empty();
        }

        log.info("Building OpenAI chat model: {} @ {}", config.getName(), 
                config.getBaseUrl() != null ? config.getBaseUrl() : "api.openai.com");

        // Dynamic construction using reflection to avoid compile-time dependency
        try {
            return buildOpenAiChatModelReflective(config);
        } catch (Exception e) {
            log.error("Failed to build OpenAI chat model: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    @Override
    public Optional<EmbeddingModel> buildEmbeddingModel(AiModelConfig config) {
        validateConfig(config);

        if (!OPENAI_AVAILABLE) {
            log.warn("OpenAI adapter: spring-ai-starter-model-openai dependency not available. " +
                    "Add it to build.gradle to enable OpenAI embedding models.");
            return Optional.empty();
        }

        log.info("Building OpenAI embedding model: {}", config.getName());

        try {
            return buildOpenAiEmbeddingModelReflective(config);
        } catch (Exception e) {
            log.error("Failed to build OpenAI embedding model: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    @Override
    public void validateConfig(AiModelConfig config) {
        if (config.getName() == null || config.getName().isBlank()) {
            throw new IllegalArgumentException("OpenAI requires a model name (e.g., 'gpt-4o', 'text-embedding-3-small')");
        }
        if (config.getApiKey() == null || config.getApiKey().isBlank()) {
            throw new IllegalArgumentException("OpenAI requires an API key from platform.openai.com");
        }
    }

    @Override
    public String getConfigurationGuide() {
        return """
                **OpenAI / OpenAI-Compatible Servers**
                
                Access OpenAI models or any OpenAI-compatible API server.
                
                • **API Key**: Get from [OpenAI Platform](https://platform.openai.com/api-keys)
                • **Model Name**: The model to use (e.g., `gpt-4o`, `text-embedding-3-small`)
                • **Base URL**: Leave empty for OpenAI, or set for compatible servers:
                  - vLLM: `http://localhost:8000/v1`
                  - LMStudio: `http://localhost:1234/v1`
                  - Ollama: `http://localhost:11434/v1`
                
                Popular models:
                - Chat: `gpt-4o`, `gpt-4o-mini`, `gpt-5`, `gpt-5-mini`
                - Embedding: `text-embedding-3-small` (1536 dims), `text-embedding-3-large` (3072 dims)
                """;
    }

    // ── Reflective construction (avoids compile-time dependency) ───────────────

    @SuppressWarnings("unchecked")
    private Optional<ChatModel> buildOpenAiChatModelReflective(AiModelConfig config) throws Exception {
        // OpenAiChatOptions.builder().apiKey(...).model(...).temperature(...).build()
        Class<?> optionsClass = Class.forName("org.springframework.ai.openai.OpenAiChatOptions");
        Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
        
        optionsBuilder = optionsBuilder.getClass().getMethod("apiKey", String.class)
                .invoke(optionsBuilder, config.getApiKey());
        optionsBuilder = optionsBuilder.getClass().getMethod("model", String.class)
                .invoke(optionsBuilder, config.getName());
        
        if (config.getTemperature() != null) {
            optionsBuilder = optionsBuilder.getClass().getMethod("temperature", Double.class)
                    .invoke(optionsBuilder, config.getTemperature());
        }
        if (config.getBaseUrl() != null && !config.getBaseUrl().isBlank()) {
            optionsBuilder = optionsBuilder.getClass().getMethod("baseUrl", String.class)
                    .invoke(optionsBuilder, config.getBaseUrl());
        }
        
        Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);
        
        // OpenAiChatModel.builder().options(options).build()
        Class<?> modelClass = Class.forName("org.springframework.ai.openai.OpenAiChatModel");
        Object modelBuilder = modelClass.getMethod("builder").invoke(null);
        modelBuilder = modelBuilder.getClass().getMethod("options", optionsClass)
                .invoke(modelBuilder, options);
        
        ChatModel model = (ChatModel) modelBuilder.getClass().getMethod("build").invoke(modelBuilder);
        return Optional.of(model);
    }

    @SuppressWarnings("unchecked")
    private Optional<EmbeddingModel> buildOpenAiEmbeddingModelReflective(AiModelConfig config) throws Exception {
        // OpenAiEmbeddingOptions.builder().apiKey(...).model(...).build()
        Class<?> optionsClass = Class.forName("org.springframework.ai.openai.OpenAiEmbeddingOptions");
        Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
        
        optionsBuilder = optionsBuilder.getClass().getMethod("apiKey", String.class)
                .invoke(optionsBuilder, config.getApiKey());
        optionsBuilder = optionsBuilder.getClass().getMethod("model", String.class)
                .invoke(optionsBuilder, config.getName());
        
        if (config.getBaseUrl() != null && !config.getBaseUrl().isBlank()) {
            optionsBuilder = optionsBuilder.getClass().getMethod("baseUrl", String.class)
                    .invoke(optionsBuilder, config.getBaseUrl());
        }
        
        Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);
        
        // OpenAiEmbeddingModel.builder().options(options).build()
        Class<?> modelClass = Class.forName("org.springframework.ai.openai.OpenAiEmbeddingModel");
        Object modelBuilder = modelClass.getMethod("builder").invoke(null);
        modelBuilder = modelBuilder.getClass().getMethod("options", optionsClass)
                .invoke(modelBuilder, options);
        
        EmbeddingModel model = (EmbeddingModel) modelBuilder.getClass().getMethod("build").invoke(modelBuilder);
        return Optional.of(model);
    }
}
