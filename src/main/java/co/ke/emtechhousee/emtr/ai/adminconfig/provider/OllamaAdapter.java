package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Provider adapter for Ollama local models.
 *
 * <p>Ollama runs locally and doesn't require API keys. Models are served from
 * a local Ollama server (default: http://localhost:11434).
 *
 * <p><b>Configuration:</b>
 * <ul>
 *   <li><b>baseUrl</b>: Ollama server URL (default: http://localhost:11434)</li>
 *   <li><b>name</b>: Model name (e.g., "bge-m3", "qwen3:4b", "llama3:8b")</li>
 *   <li><b>temperature</b>: (Optional) Generation temperature for chat models</li>
 * </ul>
 */
@Component
@Slf4j
public class OllamaAdapter implements ProviderAdapter {

    private static final String DEFAULT_BASE_URL = "http://localhost:11434";

    @Override
    public ModelProvider getProvider() {
        return ModelProvider.OLLAMA;
    }

    @Override
    public Optional<ChatModel> buildChatModel(AiModelConfig config) {
        validateConfig(config);

        String baseUrl = resolveBaseUrl(config);
        log.info("Building Ollama chat model: {} @ {}", config.getName(), baseUrl);

        OllamaApi api = OllamaApi.builder()
                .baseUrl(baseUrl)
                .build();

        OllamaChatOptions.Builder opts = OllamaChatOptions.builder()
                .model(config.getName());

        if (config.getTemperature() != null) {
            opts.temperature(config.getTemperature());
        }

        ChatModel model = OllamaChatModel.builder()
                .ollamaApi(api)
                .defaultOptions(opts.build())
                .build();

        return Optional.of(model);
    }

    @Override
    public Optional<EmbeddingModel> buildEmbeddingModel(AiModelConfig config) {
        validateConfig(config);

        String baseUrl = resolveBaseUrl(config);
        log.info("Building Ollama embedding model: {} @ {}", config.getName(), baseUrl);

        OllamaApi api = OllamaApi.builder()
                .baseUrl(baseUrl)
                .build();

        OllamaEmbeddingOptions opts = OllamaEmbeddingOptions.builder()
                .model(config.getName())
                .build();

        EmbeddingModel model = OllamaEmbeddingModel.builder()
                .ollamaApi(api)
                .defaultOptions(opts)
                .build();

        return Optional.of(model);
    }

    @Override
    public void validateConfig(AiModelConfig config) {
        if (config.getName() == null || config.getName().isBlank()) {
            throw new IllegalArgumentException("Ollama requires a model name (e.g., 'bge-m3', 'qwen3:4b')");
        }
    }

    @Override
    public String getConfigurationGuide() {
        return """
                **Ollama (Local Models)**
                
                Ollama runs AI models locally on your machine or network.
                
                • **Base URL**: Your Ollama server address (default: http://localhost:11434)
                • **Model Name**: The model to use (e.g., `bge-m3`, `qwen3:4b`, `llama3:8b`)
                • **API Key**: Not required (local server)
                
                Popular models:
                - Embedding: `bge-m3` (1024 dims), `nomic-embed-text` (768 dims)
                - Chat: `qwen3:4b`, `llama3:8b`, `mistral:7b`
                
                Run `ollama pull <model>` to download models first.
                """;
    }

    private String resolveBaseUrl(AiModelConfig config) {
        return (config.getBaseUrl() == null || config.getBaseUrl().isBlank())
                ? DEFAULT_BASE_URL
                : config.getBaseUrl();
    }
}
