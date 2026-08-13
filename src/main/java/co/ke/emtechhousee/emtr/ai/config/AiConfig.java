package co.ke.emtechhousee.emtr.ai.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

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
