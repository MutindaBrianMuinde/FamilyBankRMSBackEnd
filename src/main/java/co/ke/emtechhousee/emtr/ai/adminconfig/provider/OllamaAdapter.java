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
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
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
 *
 * <p><b>Timeout Configuration:</b>
 * <p>Uses extended read timeout (5 minutes) to handle large embedding batches during
 * migration operations. The default Spring AI timeout (~10s) is insufficient for
 * bulk re-embedding with models like bge-m3.
 */
@Component
@Slf4j
public class OllamaAdapter implements ProviderAdapter {

    private static final String DEFAULT_BASE_URL = "http://localhost:11434";
    
    /** Read timeout for Ollama API calls — bge-m3 embeddings can take 30+ seconds for large batches */
    private static final Duration READ_TIMEOUT = Duration.ofMinutes(5);

    /**
     * Spring AI's default retry template makes 10 attempts on transient errors. When Ollama sits
     * behind a gateway that times out (nginx 504 after 60s), that turns one slow call into ~10
     * minutes of invisible retries. Two attempts is enough for a genuine blip and surfaces the
     * gateway error quickly.
     */
    private static final RetryTemplate RETRY_TEMPLATE = RetryTemplate.builder()
            .maxAttempts(2)
            .fixedBackoff(1_000)
            .retryOn(TransientAiException.class)
            .build();

    @Override
    public ModelProvider getProvider() {
        return ModelProvider.OLLAMA;
    }

    @Override
    public Optional<ChatModel> buildChatModel(AiModelConfig config) {
        validateConfig(config);

        String baseUrl = resolveBaseUrl(config);
        log.info("Building Ollama chat model: {} @ {} (read timeout: {})", config.getName(), baseUrl, READ_TIMEOUT);

        OllamaApi api = OllamaApi.builder()
                .baseUrl(baseUrl)
                .restClientBuilder(restClientBuilder())
                .build();

        OllamaChatOptions.Builder opts = OllamaChatOptions.builder()
                .model(config.getName());

        if (config.getTemperature() != null) {
            opts.temperature(config.getTemperature());
        }
        if (config.getContextWindow() != null && config.getContextWindow() > 0) {
            opts.numCtx(Math.toIntExact(config.getContextWindow()));
        }
        if (config.getMaxOutputTokens() != null && config.getMaxOutputTokens() > 0) {
            opts.numPredict(config.getMaxOutputTokens());
        }

        ChatModel model = OllamaChatModel.builder()
                .ollamaApi(api)
                .defaultOptions(opts.build())
                .retryTemplate(RETRY_TEMPLATE)
                .build();

        return Optional.of(model);
    }

    @Override
    public Optional<EmbeddingModel> buildEmbeddingModel(AiModelConfig config) {
        validateConfig(config);

        String baseUrl = resolveBaseUrl(config);
        log.info("Building Ollama embedding model: {} @ {} (read timeout: {})", config.getName(), baseUrl, READ_TIMEOUT);

        OllamaApi api = OllamaApi.builder()
                .baseUrl(baseUrl)
                .restClientBuilder(restClientBuilder())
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

    // ── Model listing (for admin live model-search) ───────────────────────────

    @Override
    public boolean supportsModelListing() {
        return true;
    }

    /**
     * Lists locally-pulled models via {@code GET {baseUrl}/api/tags} (no auth — local server).
     * Response shape: {@code {"models":[{"name":"qwen3:4b", ...}]}}. Names include the tag.
     */
    @Override
    public List<String> listAvailableModels(AiModelConfig config) {
        String base = resolveBaseUrl(config);
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String url = base + "/api/tags";
        var root = ModelListingHttp.getJson(url, null);
        return ModelListingHttp.extractArrayField(root, "models", "name");
    }

    /**
     * Creates a RestClient.Builder with extended read timeout for Ollama API calls.
     * This fixes timeout issues during bulk migration re-embedding operations.
     */
    private RestClient.Builder restClientBuilder() {
        return RestClient.builder()
                .requestFactory(clientHttpRequestFactory());
    }

    /**
     * Creates a ClientHttpRequestFactory with extended read timeout.
     * Uses JDK HttpClient (Spring 6.1+) which supports setReadTimeout directly.
     */
    private ClientHttpRequestFactory clientHttpRequestFactory() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }
}
