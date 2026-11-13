package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Provider adapter for AWS Bedrock unified API.
 *
 * <p>Bedrock provides access to multiple model providers through AWS infrastructure:
 * Anthropic Claude, Amazon Titan, Amazon Nova, Meta Llama, Mistral AI, Cohere.
 *
 * <p><b>Configuration:</b>
 * <ul>
 *   <li><b>awsAccessKey</b>: AWS Access Key ID (required)</li>
 *   <li><b>awsSecretKey</b>: AWS Secret Access Key (required)</li>
 *   <li><b>awsRegion</b>: AWS Region (e.g., "us-east-1") (required)</li>
 *   <li><b>awsSessionToken</b>: (Optional) Session token for temporary credentials</li>
 *   <li><b>name</b>: Model ID (e.g., "us.anthropic.claude-haiku-4-5-20251001-v1:0")</li>
 * </ul>
 *
 * <p><b>Note:</b> Requires `spring-ai-starter-model-bedrock-converse` dependency.
 */
@Component
@Slf4j
public class BedrockAdapter implements ProviderAdapter {

    private static final boolean BEDROCK_AVAILABLE = isBedrockAvailable();

    private static boolean isBedrockAvailable() {
        try {
            Class.forName("org.springframework.ai.bedrock.converse.BedrockProxyChatModel");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    @Override
    public ModelProvider getProvider() {
        return ModelProvider.BEDROCK;
    }

    @Override
    public Optional<ChatModel> buildChatModel(AiModelConfig config) {
        validateConfig(config);

        if (!BEDROCK_AVAILABLE) {
            log.warn("Bedrock adapter: spring-ai-starter-model-bedrock-converse dependency not available. " +
                    "Add it to build.gradle to enable AWS Bedrock models.");
            return Optional.empty();
        }

        log.info("Building Bedrock chat model: {} in region {}", config.getName(), config.getAwsRegion());

        try {
            return buildBedrockChatModelReflective(config);
        } catch (Exception e) {
            log.error("Failed to build Bedrock chat model: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    @Override
    public Optional<EmbeddingModel> buildEmbeddingModel(AiModelConfig config) {
        validateConfig(config);

        if (!BEDROCK_AVAILABLE) {
            log.warn("Bedrock adapter: spring-ai-starter-model-bedrock-converse dependency not available. " +
                    "Add it to build.gradle to enable AWS Bedrock embedding models.");
            return Optional.empty();
        }

        log.info("Building Bedrock embedding model: {} in region {}", config.getName(), config.getAwsRegion());

        // Note: Bedrock uses different embedding model classes (TitanEmbeddingModel, CohereEmbeddingModel)
        // For simplicity, return empty and log guidance
        log.warn("Bedrock embedding models require specific implementations (Titan, Cohere). " +
                "Currently only chat models are supported via the unified Converse API.");
        return Optional.empty();
    }

    @Override
    public void validateConfig(AiModelConfig config) {
        if (config.getName() == null || config.getName().isBlank()) {
            throw new IllegalArgumentException("Bedrock requires a model ID (e.g., 'us.anthropic.claude-haiku-4-5-20251001-v1:0')");
        }
        if (config.getAwsAccessKey() == null || config.getAwsAccessKey().isBlank()) {
            throw new IllegalArgumentException("Bedrock requires AWS Access Key ID");
        }
        if (config.getAwsSecretKey() == null || config.getAwsSecretKey().isBlank()) {
            throw new IllegalArgumentException("Bedrock requires AWS Secret Access Key");
        }
        if (config.getAwsRegion() == null || config.getAwsRegion().isBlank()) {
            throw new IllegalArgumentException("Bedrock requires AWS Region (e.g., 'us-east-1')");
        }
    }

    @Override
    public String getConfigurationGuide() {
        return """
                **AWS Bedrock (Unified API)**
                
                Access multiple model providers through AWS infrastructure.
                
                • **AWS Access Key**: Your AWS Access Key ID
                • **AWS Secret Key**: Your AWS Secret Access Key
                • **AWS Region**: Region where Bedrock is enabled (e.g., `us-east-1`, `eu-west-1`)
                • **Session Token**: (Optional) For temporary credentials
                • **Model ID**: Bedrock model identifier
                
                Available models (enable in AWS Bedrock Console → Model Access):
                - Claude: `us.anthropic.claude-haiku-4-5-20251001-v1:0`, `us.anthropic.claude-sonnet-4-20250514-v1:0`
                - Titan: `amazon.titan-text-lite-v1`, `amazon.titan-embed-text-v2:0`
                - Nova: `amazon.nova-micro-v1:0`, `amazon.nova-lite-v1:0`, `amazon.nova-pro-v1:0`
                - Llama: `meta.llama3-8b-instruct-v1:0`
                - Mistral: `mistral.mistral-7b-instruct-v0:2`
                
                Benefits: Enterprise security, unified billing, no per-provider API keys.
                """;
    }

    // ── Reflective construction (avoids compile-time dependency) ───────────────

    @SuppressWarnings("unchecked")
    private Optional<ChatModel> buildBedrockChatModelReflective(AiModelConfig config) throws Exception {
        // Build AWS credentials provider
        Class<?> credentialsClass = Class.forName("software.amazon.awssdk.auth.credentials.StaticCredentialsProvider");
        Class<?> awsCredsClass = Class.forName("software.amazon.awssdk.auth.credentials.AwsBasicCredentials");
        
        Object awsCreds;
        if (config.getAwsSessionToken() != null && !config.getAwsSessionToken().isBlank()) {
            // Use session credentials
            Class<?> sessionCredsClass = Class.forName("software.amazon.awssdk.auth.credentials.AwsSessionCredentials");
            awsCreds = sessionCredsClass.getMethod("create", String.class, String.class, String.class)
                    .invoke(null, config.getAwsAccessKey(), config.getAwsSecretKey(), config.getAwsSessionToken());
        } else {
            // Use basic credentials
            awsCreds = awsCredsClass.getMethod("create", String.class, String.class)
                    .invoke(null, config.getAwsAccessKey(), config.getAwsSecretKey());
        }
        
        Object credentialsProvider = credentialsClass.getMethod("create", 
                Class.forName("software.amazon.awssdk.auth.credentials.AwsCredentials"))
                .invoke(null, awsCreds);

        // Build Region
        Class<?> regionClass = Class.forName("software.amazon.awssdk.regions.Region");
        Object region = regionClass.getMethod("of", String.class).invoke(null, config.getAwsRegion());

        // Build BedrockRuntimeClient
        Class<?> clientBuilderClass = Class.forName("software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient");
        Object clientBuilder = clientBuilderClass.getMethod("builder").invoke(null);
        
        clientBuilder = clientBuilder.getClass().getMethod("region", regionClass).invoke(clientBuilder, region);
        clientBuilder = clientBuilder.getClass().getMethod("credentialsProvider", 
                Class.forName("software.amazon.awssdk.auth.credentials.AwsCredentialsProvider"))
                .invoke(clientBuilder, credentialsProvider);
        
        Object bedrockClient = clientBuilder.getClass().getMethod("build").invoke(clientBuilder);

        // Build BedrockChatOptions
        Class<?> chatOptionsClass = Class.forName("org.springframework.ai.bedrock.converse.BedrockChatOptions");
        Object optionsBuilder = chatOptionsClass.getMethod("builder").invoke(null);
        
        optionsBuilder = optionsBuilder.getClass().getMethod("model", String.class)
                .invoke(optionsBuilder, config.getName());
        
        if (config.getTemperature() != null) {
            optionsBuilder = optionsBuilder.getClass().getMethod("temperature", Double.class)
                    .invoke(optionsBuilder, config.getTemperature());
        }
        if (config.getMaxOutputTokens() != null) {
            optionsBuilder = optionsBuilder.getClass().getMethod("maxTokens", Integer.class)
                    .invoke(optionsBuilder, config.getMaxOutputTokens());
        }
        
        Object options = optionsBuilder.getClass().getMethod("build").invoke(optionsBuilder);

        // Build BedrockProxyChatModel
        Class<?> modelClass = Class.forName("org.springframework.ai.bedrock.converse.BedrockProxyChatModel");
        Object modelBuilder = modelClass.getMethod("builder").invoke(null);
        
        modelBuilder = modelBuilder.getClass().getMethod("bedrockRuntimeClient", 
                Class.forName("software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient"))
                .invoke(modelBuilder, bedrockClient);
        modelBuilder = modelBuilder.getClass().getMethod("defaultOptions", chatOptionsClass)
                .invoke(modelBuilder, options);
        
        ChatModel model = (ChatModel) modelBuilder.getClass().getMethod("build").invoke(modelBuilder);
        return Optional.of(model);
    }
}
