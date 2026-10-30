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

    // ── Model listing (for admin live model-search) ───────────────────────────

    @Override
    public boolean supportsModelListing() {
        return true;
    }

    /**
     * Lists models via {@code GET {host}/v1/models} with Bearer auth. Works for OpenAI and
     * OpenAI-compatible servers (vLLM, LMStudio) when a baseUrl is supplied. Response shape:
     * {@code {"data":[{"id":"gpt-4o", ...}]}}.
     */
    @Override
    public List<String> listAvailableModels(AiModelConfig config) {
        String host = (config.getBaseUrl() == null || config.getBaseUrl().isBlank())
                ? "https://api.openai.com"
                : normalizeBaseUrl(config.getBaseUrl());
        String url = host + "/v1/models";
        var root = ModelListingHttp.getJson(url, h -> h.setBearerAuth(config.getApiKey()));
        return ModelListingHttp.extractArrayField(root, "data", "id");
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
        // Spring AI 1.1.x: apiKey + baseUrl live on OpenAiApi, NOT on OpenAiChatOptions.
        //   OpenAiApi api = OpenAiApi.builder().apiKey(key)[.baseUrl(url)].build();
        //   OpenAiChatOptions opts = OpenAiChatOptions.builder().model(name)[.temperature(t)].build();
        //   OpenAiChatModel model = OpenAiChatModel.builder().openAiApi(api).defaultOptions(opts).build();
        Object openAiApi = buildOpenAiApiReflective(config);

        Class<?> optionsClass = Class.forName("org.springframework.ai.openai.OpenAiChatOptions");
        Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
        optionsBuilder = optionsBuilder.getClass().getMethod("model", String.class)
                .invoke(optionsBuilder, config.getName());
        if (config.getTemperature() != null) {
            optionsBuilder = optionsBuilder.getClass().getMethod("temperature", Double.class)
                    .invoke(optionsBuilder, config.getTemperature());
        }
        Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);

        Class<?> apiClass = Class.forName("org.springframework.ai.openai.api.OpenAiApi");
        Class<?> modelClass = Class.forName("org.springframework.ai.openai.OpenAiChatModel");
        Object modelBuilder = modelClass.getMethod("builder").invoke(null);
        modelBuilder = modelBuilder.getClass().getMethod("openAiApi", apiClass)
                .invoke(modelBuilder, openAiApi);
        modelBuilder = modelBuilder.getClass().getMethod("defaultOptions", optionsClass)
                .invoke(modelBuilder, options);

        ChatModel model = (ChatModel) modelBuilder.getClass().getMethod("build").invoke(modelBuilder);
        return Optional.of(model);
    }

    @SuppressWarnings("unchecked")
    private Optional<EmbeddingModel> buildOpenAiEmbeddingModelReflective(AiModelConfig config) throws Exception {
        // Spring AI 1.1.x: apiKey + baseUrl live on OpenAiApi. OpenAiEmbeddingModel has NO builder;
        // it is constructed via: new OpenAiEmbeddingModel(OpenAiApi, MetadataMode, OpenAiEmbeddingOptions).
        Object openAiApi = buildOpenAiApiReflective(config);

        Class<?> optionsClass = Class.forName("org.springframework.ai.openai.OpenAiEmbeddingOptions");
        Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
        optionsBuilder = optionsBuilder.getClass().getMethod("model", String.class)
                .invoke(optionsBuilder, config.getName());
        Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);

        Class<?> apiClass = Class.forName("org.springframework.ai.openai.api.OpenAiApi");
        Class<?> metadataModeClass = Class.forName("org.springframework.ai.document.MetadataMode");
        Object embedMode = Enum.valueOf((Class<Enum>) metadataModeClass, "EMBED");

        Class<?> modelClass = Class.forName("org.springframework.ai.openai.OpenAiEmbeddingModel");
        EmbeddingModel model = (EmbeddingModel) modelClass
                .getConstructor(apiClass, metadataModeClass, optionsClass)
                .newInstance(openAiApi, embedMode, options);
        return Optional.of(model);
    }

    /**
     * Build an {@code org.springframework.ai.openai.api.OpenAiApi} via reflection.
     * The API key and (optional) base URL live on this object in Spring AI 1.1.x.
     */
    private Object buildOpenAiApiReflective(AiModelConfig config) throws Exception {
        Class<?> apiClass = Class.forName("org.springframework.ai.openai.api.OpenAiApi");
        Object apiBuilder = apiClass.getMethod("builder").invoke(null);
        // Builder has both apiKey(String) and apiKey(ApiKey); use the String overload explicitly.
        apiBuilder = apiBuilder.getClass().getMethod("apiKey", String.class)
                .invoke(apiBuilder, config.getApiKey());
        if (config.getBaseUrl() != null && !config.getBaseUrl().isBlank()) {
            apiBuilder = apiBuilder.getClass().getMethod("baseUrl", String.class)
                    .invoke(apiBuilder, normalizeBaseUrl(config.getBaseUrl()));
        }
        return apiBuilder.getClass().getMethod("build").invoke(apiBuilder);
    }

    /**
     * Normalize a user-supplied base URL for Spring AI's {@code OpenAiApi}.
     *
     * <p>Spring AI 1.1.x treats {@code baseUrl} as the <b>host root</b> and appends the API
     * path itself (default {@code /v1/chat/completions} and {@code /v1/embeddings}). The admin
     * UI, however, asks users for {@code /v1}-style URLs (e.g. {@code https://api.openai.com/v1},
     * {@code http://localhost:8000/v1} for vLLM/LMStudio). Passing those through verbatim yields a
     * doubled path like {@code https://api.openai.com/v1/v1/chat/completions} → HTTP 404.
     *
     * <p>This strips any trailing slash and a single trailing {@code /v1} segment so the final
     * request URL resolves correctly for both OpenAI and OpenAI-compatible servers.
     */
    static String normalizeBaseUrl(String baseUrl) {
        String url = baseUrl.strip();
        // Drop trailing slashes.
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        // Drop a single trailing "/v1" segment (case-insensitive) that Spring AI will re-add.
        if (url.toLowerCase().endsWith("/v1")) {
            url = url.substring(0, url.length() - 3);
        }
        // Remove any slash exposed by stripping "/v1".
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }
}
