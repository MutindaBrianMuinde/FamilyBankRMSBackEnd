package co.ke.emtechhousee.emtr.ai.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

@Configuration
@Slf4j
public class AiConfig {

    private final AiProperties aiProperties;
    private final EmbeddingModel embeddingModel;

    public AiConfig(AiProperties aiProperties, EmbeddingModel embeddingModel) {
        this.aiProperties = aiProperties;
        this.embeddingModel = embeddingModel;
    }

    /**
     * RestTemplate for AI-related HTTP calls (e.g., Gemini Batch API).
     * Configured with generous timeouts for batch operations.
     */
    @Bean
    public RestTemplate aiRestTemplate(RestTemplateBuilder builder) {
        return builder
                .connectTimeout(Duration.ofSeconds(30))
                .readTimeout(Duration.ofMinutes(5))  // Batch downloads can be large
                .build();
    }

    /**
     * Logs active AI provider config on startup so any mismatch (e.g. after a provider switch)
     * is immediately visible in the boot log rather than discovered at query time.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void logAiConfig() {
        log.info("AI layer active — embedding: {}/{} ({}d) | chat: {}/{}",
                aiProperties.getEmbedding().getProvider(),
                aiProperties.getEmbedding().getModel(),
                aiProperties.getEmbedding().getDimension(),
                aiProperties.getChat().getProvider(),
                aiProperties.getChat().getModel());
    }
}
