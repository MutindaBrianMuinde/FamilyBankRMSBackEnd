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
 * Provider adapter for Azure-hosted OpenAI models.
 *
 * <p>Uses reflection to build models since the Azure OpenAI dependency may not be present.
 * If the required classes are not on the classpath, model building gracefully returns empty.
 *
 * <p><b>Configuration:</b>
 * <ul>
 *   <li><b>apiKey</b>: Azure OpenAI deployment key (required)</li>
 *   <li><b>baseUrl</b>: Azure endpoint (required, e.g., https://myresource.openai.azure.com)</li>
 *   <li><b>name</b>: Deployment name (not the OpenAI model name)</li>
 *   <li><b>temperature</b>: (Optional) Generation temperature for chat models</li>
 * </ul>
 *
 * <p><b>Dependency:</b> Requires spring-ai-starter-model-azure-openai
 */
@Component
@Slf4j
public class AzureOpenAiAdapter implements ProviderAdapter {

    // Class names for Azure OpenAI
    private static final String CHAT_MODEL_CLASS = "org.springframework.ai.azure.openai.AzureOpenAiChatModel";
    private static final String CHAT_OPTIONS_CLASS = "org.springframework.ai.azure.openai.AzureOpenAiChatOptions";
    private static final String EMBEDDING_MODEL_CLASS = "org.springframework.ai.azure.openai.AzureOpenAiEmbeddingModel";
    private static final String EMBEDDING_OPTIONS_CLASS = "org.springframework.ai.azure.openai.AzureOpenAiEmbeddingOptions";

    @Override
    public ModelProvider getProvider() {
        return ModelProvider.AZURE_OPENAI;
    }

    @Override
    public boolean supportsChatModel() {
        try {
            Class.forName(CHAT_MODEL_CLASS);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    @Override
    public boolean supportsEmbeddingModel() {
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

        try {
            Class<?> chatModelClass = Class.forName(CHAT_MODEL_CLASS);
            Class<?> optionsClass = Class.forName(CHAT_OPTIONS_CLASS);

            log.info("Building Azure OpenAI chat model: {} @ {}", config.getName(), config.getBaseUrl());

            // Build options: AzureOpenAiChatOptions.builder().deploymentName(name).temperature(t).build()
            Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
            optionsBuilder.getClass().getMethod("deploymentName", String.class)
                    .invoke(optionsBuilder, config.getName());
            
            if (config.getTemperature() != null) {
                optionsBuilder.getClass().getMethod("temperature", Double.class)
                        .invoke(optionsBuilder, config.getTemperature());
            }
            
            if (config.getMaxOutputTokens() != null) {
                optionsBuilder.getClass().getMethod("maxTokens", Integer.class)
                        .invoke(optionsBuilder, config.getMaxOutputTokens());
            }
            
            Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);

            // Build chat model using builder pattern
            Object chatModelBuilder = chatModelClass.getMethod("builder").invoke(null);
            
            // Set Azure-specific configuration
            chatModelBuilder.getClass().getMethod("apiKey", String.class)
                    .invoke(chatModelBuilder, config.getApiKey());
            chatModelBuilder.getClass().getMethod("endpoint", String.class)
                    .invoke(chatModelBuilder, config.getBaseUrl());
            chatModelBuilder.getClass().getMethod("defaultOptions", optionsClass)
                    .invoke(chatModelBuilder, options);
            
            Object chatModel = chatModelBuilder.getClass().getMethod("build").invoke(chatModelBuilder);

            return Optional.of((ChatModel) chatModel);

        } catch (ClassNotFoundException e) {
            log.warn("Azure OpenAI chat classes not found. Add spring-ai-starter-model-azure-openai dependency.");
            return Optional.empty();
        } catch (Exception e) {
            log.error("Failed to build Azure OpenAI chat model via reflection: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    @Override
    public Optional<EmbeddingModel> buildEmbeddingModel(AiModelConfig config) {
        validateConfig(config);

        try {
            Class<?> embeddingModelClass = Class.forName(EMBEDDING_MODEL_CLASS);
            Class<?> optionsClass = Class.forName(EMBEDDING_OPTIONS_CLASS);

            log.info("Building Azure OpenAI embedding model: {} @ {}", config.getName(), config.getBaseUrl());

            // Build options: AzureOpenAiEmbeddingOptions.builder().deploymentName(name).build()
            Object optionsBuilder = optionsClass.getMethod("builder").invoke(null);
            optionsBuilder.getClass().getMethod("deploymentName", String.class)
                    .invoke(optionsBuilder, config.getName());
            
            if (config.getDimension() != null) {
                try {
                    optionsBuilder.getClass().getMethod("dimensions", Integer.class)
                            .invoke(optionsBuilder, config.getDimension());
                } catch (NoSuchMethodException ignored) {
                    // Dimension may not be configurable for all embedding options
                }
            }
            
            Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);

            // Build embedding model using builder pattern
            Object embeddingModelBuilder = embeddingModelClass.getMethod("builder").invoke(null);
            
            embeddingModelBuilder.getClass().getMethod("apiKey", String.class)
                    .invoke(embeddingModelBuilder, config.getApiKey());
            embeddingModelBuilder.getClass().getMethod("endpoint", String.class)
                    .invoke(embeddingModelBuilder, config.getBaseUrl());
            embeddingModelBuilder.getClass().getMethod("defaultOptions", optionsClass)
                    .invoke(embeddingModelBuilder, options);
            
            Object embeddingModel = embeddingModelBuilder.getClass().getMethod("build").invoke(embeddingModelBuilder);

            return Optional.of((EmbeddingModel) embeddingModel);

        } catch (ClassNotFoundException e) {
            log.warn("Azure OpenAI embedding classes not found. Add spring-ai-starter-model-azure-openai dependency.");
            return Optional.empty();
        } catch (Exception e) {
            log.error("Failed to build Azure OpenAI embedding model via reflection: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    @Override
    public void validateConfig(AiModelConfig config) {
        if (config.getName() == null || config.getName().isBlank()) {
            throw new IllegalArgumentException("Azure OpenAI requires a deployment name");
        }
        if (config.getApiKey() == null || config.getApiKey().isBlank()) {
            throw new IllegalArgumentException("Azure OpenAI requires an API key");
        }
        if (config.getBaseUrl() == null || config.getBaseUrl().isBlank()) {
            throw new IllegalArgumentException("Azure OpenAI requires an endpoint URL (e.g., https://myresource.openai.azure.com)");
        }
    }

    // ── Model listing (for admin live model-search) ───────────────────────────

    private static final String AZURE_API_VERSION = "2024-10-21";

    @Override
    public boolean supportsModelListing() {
        return true;
    }

    /**
     * Lists models/deployments available on the Azure resource via
     * {@code GET {endpoint}/openai/models?api-version=...} with the {@code api-key} header.
     * Response shape: {@code {"data":[{"id":"gpt-4o", ...}]}}. Requires a baseUrl (the Azure
     * endpoint) and an API key, so the UI only calls this once both are present.
     */
    @Override
    public List<String> listAvailableModels(AiModelConfig config) {
        if (config.getBaseUrl() == null || config.getBaseUrl().isBlank()
                || config.getApiKey() == null || config.getApiKey().isBlank()) {
            return List.of();
        }
        String endpoint = config.getBaseUrl().strip();
        while (endpoint.endsWith("/")) {
            endpoint = endpoint.substring(0, endpoint.length() - 1);
        }
        String url = endpoint + "/openai/models?api-version=" + AZURE_API_VERSION;
        var root = ModelListingHttp.getJson(url, h -> h.set("api-key", config.getApiKey()));
        return ModelListingHttp.extractArrayField(root, "data", "id");
    }

    @Override
    public String getConfigurationGuide() {
        return """
                **Azure OpenAI**
                
                Azure-hosted OpenAI models with enterprise features and regional deployment.
                
                • **Base URL**: Your Azure endpoint (e.g., https://myresource.openai.azure.com)
                • **API Key**: Azure deployment key from Azure Portal
                • **Model Name**: Your deployment name (not the OpenAI model name)
                
                Common deployments:
                - Chat: Deploy gpt-4, gpt-4o, gpt-35-turbo
                - Embedding: Deploy text-embedding-ada-002, text-embedding-3-small
                
                Requires `spring-ai-starter-model-azure-openai` dependency.
                """;
    }
}
