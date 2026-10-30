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
 * Provider adapter for Google Gemini models via Google AI Studio.
 *
 * <p>Supports both chat (Gemini Flash, Pro) and embedding (gemini-embedding) models.
 * Uses reflection to build models, making it resilient to API changes across Spring AI versions.
 * Embedding support requires the separate `spring-ai-starter-model-google-genai-embedding`
 * dependency; if not present, embedding model building gracefully returns empty.
 *
 * <p><b>Configuration:</b>
 * <ul>
 *   <li><b>apiKey</b>: Google AI Studio API key (required)</li>
 *   <li><b>name</b>: Model name (e.g., "gemini-2.5-flash", "text-embedding-004")</li>
 *   <li><b>temperature</b>: (Optional) Generation temperature for chat models</li>
 * </ul>
 */
@Component
@Slf4j
public class GoogleGenAiAdapter implements ProviderAdapter {

    // Class names - these are in the main google-genai dependency
    private static final String CLIENT_CLASS = "com.google.genai.Client";
    private static final String CHAT_MODEL_CLASS = "org.springframework.ai.google.genai.GoogleGenAiChatModel";
    private static final String CHAT_OPTIONS_CLASS = "org.springframework.ai.google.genai.GoogleGenAiChatOptions";
    
    // Embedding classes are in a separate dependency that may not be on the classpath
    private static final String EMBEDDING_MODEL_CLASS = 
            "org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingModel";
    private static final String EMBEDDING_OPTIONS_CLASS = 
            "org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions";
    // NOTE: ConnectionDetails lives in the base package `...google.genai`, NOT `...google.genai.text`
    // (unlike the model/options classes). Using the wrong package throws ClassNotFoundException,
    // which was surfacing as a misleading "add the embedding dependency" warning.
    private static final String EMBEDDING_CONNECTION_CLASS = 
            "org.springframework.ai.google.genai.GoogleGenAiEmbeddingConnectionDetails";

    @Override
    public ModelProvider getProvider() {
        return ModelProvider.GOOGLE;
    }

    @Override
    public boolean supportsEmbeddingModel() {
        // Only return true if the embedding classes are available
        try {
            Class.forName(EMBEDDING_MODEL_CLASS);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    @Override
    public Optional<ChatModel> buildChatModel(AiModelConfig config) {
        validateConfig(config);

        log.info("Building Google GenAI chat model: {}", config.getName());

        try {
            // Build the Google GenAI client: Client.builder().apiKey(key).build()
            Class<?> clientClass = Class.forName(CLIENT_CLASS);
            Object clientBuilder = clientClass.getMethod("builder").invoke(null);
            clientBuilder.getClass().getMethod("apiKey", String.class)
                    .invoke(clientBuilder, config.getApiKey());
            Object client = clientBuilder.getClass().getMethod("build").invoke(clientBuilder);

            // Build chat options: GoogleGenAiChatOptions.builder().model(name).temperature(t).build()
            Class<?> optionsClass = Class.forName(CHAT_OPTIONS_CLASS);
            Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
            optionsBuilder.getClass().getMethod("model", String.class)
                    .invoke(optionsBuilder, config.getName());
            
            if (config.getTemperature() != null) {
                optionsBuilder.getClass().getMethod("temperature", Double.class)
                        .invoke(optionsBuilder, config.getTemperature());
            }
            
            if (config.getMaxOutputTokens() != null) {
                optionsBuilder.getClass().getMethod("maxOutputTokens", Integer.class)
                        .invoke(optionsBuilder, config.getMaxOutputTokens());
            }
            
            Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);

            // Build the chat model using the builder pattern (Spring AI 1.1+)
            Class<?> chatModelClass = Class.forName(CHAT_MODEL_CLASS);
            Object chatModelBuilder = chatModelClass.getMethod("builder").invoke(null);
            
            // Try different method names for setting the client (API may vary)
            boolean clientSet = false;
            for (String methodName : new String[]{"genAiClient", "client", "googleGenAiClient"}) {
                try {
                    chatModelBuilder.getClass().getMethod(methodName, clientClass)
                            .invoke(chatModelBuilder, client);
                    clientSet = true;
                    break;
                } catch (NoSuchMethodException ignored) {
                }
            }
            
            if (!clientSet) {
                log.error("Could not find a method to set the client on GoogleGenAiChatModel.Builder");
                return Optional.empty();
            }
            
            // Set default options
            chatModelBuilder.getClass().getMethod("defaultOptions", optionsClass)
                    .invoke(chatModelBuilder, options);
            
            Object chatModel = chatModelBuilder.getClass().getMethod("build").invoke(chatModelBuilder);

            return Optional.of((ChatModel) chatModel);

        } catch (ClassNotFoundException e) {
            log.error("Google GenAI classes not found. Ensure spring-ai-starter-model-google-genai dependency is present.");
            return Optional.empty();
        } catch (Exception e) {
            log.error("Failed to build Google GenAI chat model via reflection: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    @Override
    public Optional<EmbeddingModel> buildEmbeddingModel(AiModelConfig config) {
        validateConfig(config);

        // Use reflection to build embedding model if the classes are available
        try {
            Class<?> connectionClass = Class.forName(EMBEDDING_CONNECTION_CLASS);
            Class<?> optionsClass = Class.forName(EMBEDDING_OPTIONS_CLASS);
            Class<?> modelClass = Class.forName(EMBEDDING_MODEL_CLASS);

            log.info("Building Google GenAI embedding model: {}", config.getName());

            // Build connection details: GoogleGenAiEmbeddingConnectionDetails.builder().apiKey(key).build()
            Object connectionBuilder = connectionClass.getMethod("builder").invoke(null);
            connectionBuilder.getClass().getMethod("apiKey", String.class)
                    .invoke(connectionBuilder, config.getApiKey());
            Object connectionDetails = connectionBuilder.getClass().getMethod("build").invoke(connectionBuilder);

            // Build options: GoogleGenAiTextEmbeddingOptions.builder().model(name).build()
            Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
            optionsBuilder.getClass().getMethod("model", String.class)
                    .invoke(optionsBuilder, config.getName());
            
            // Set dimension if specified
            if (config.getDimension() != null) {
                try {
                    optionsBuilder.getClass().getMethod("dimensions", Integer.class)
                            .invoke(optionsBuilder, config.getDimension());
                } catch (NoSuchMethodException e) {
                    log.debug("Dimension setting not available for this embedding options class");
                }
            }
            
            Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);

            // Construct embedding model: new GoogleGenAiTextEmbeddingModel(connectionDetails, options)
            Object embeddingModel = modelClass.getConstructor(connectionClass, optionsClass)
                    .newInstance(connectionDetails, options);

            return Optional.of((EmbeddingModel) embeddingModel);

        } catch (ClassNotFoundException e) {
            log.warn("Google GenAI embedding class not found: '{}'. If the spring-ai-starter-model-google-genai-embedding " +
                    "dependency is present, this usually means the class's fully-qualified name is wrong for this Spring AI version.",
                    e.getMessage());
            return Optional.empty();
        } catch (Exception e) {
            log.error("Failed to build Google GenAI embedding model via reflection: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    @Override
    public void validateConfig(AiModelConfig config) {
        if (config.getName() == null || config.getName().isBlank()) {
            throw new IllegalArgumentException("Google GenAI requires a model name (e.g., 'gemini-2.5-flash')");
        }
        if (config.getApiKey() == null || config.getApiKey().isBlank()) {
            throw new IllegalArgumentException("Google GenAI requires an API key from Google AI Studio");
        }
    }

    // ── Model listing (for admin live model-search) ───────────────────────────

    private static final String MODELS_LIST_URL =
            "https://generativelanguage.googleapis.com/v1beta/models?key=";

    @Override
    public boolean supportsModelListing() {
        return true;
    }

    /**
     * Lists Gemini models via {@code GET v1beta/models?key=<apiKey>}. Response shape:
     * {@code {"models":[{"name":"models/gemini-2.5-flash", ...}]}}. The {@code models/} prefix is
     * stripped so names match what the admin types (e.g. {@code gemini-2.5-flash}).
     */
    @Override
    public List<String> listAvailableModels(AiModelConfig config) {
        String url = MODELS_LIST_URL + config.getApiKey();
        var root = ModelListingHttp.getJson(url, null);
        List<String> names = ModelListingHttp.extractArrayField(root, "models", "name");
        return names.stream()
                .map(n -> n.startsWith("models/") ? n.substring("models/".length()) : n)
                .toList();
    }

    @Override
    public String getConfigurationGuide() {
        return """
                **Google Gemini (Google AI Studio)**
                
                Access Gemini models through Google's AI Studio API.
                
                • **API Key**: Get from [Google AI Studio](https://aistudio.google.com) → Get API Key
                • **Model Name**: The Gemini model to use
                • **Base URL**: Not required (uses default Google endpoint)
                
                Popular models:
                - Chat: `gemini-2.5-flash` (fast), `gemini-2.0-flash` (faster)
                - Embedding: `text-embedding-004` (768 dims), `text-embedding-005` (768 dims)
                
                Note: Embedding support requires `spring-ai-starter-model-google-genai-embedding` dependency.
                """;
    }
}
