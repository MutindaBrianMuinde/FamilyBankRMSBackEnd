package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ChunkingStrategy;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelType;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfileBuildStatus;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RuntimeProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiModelConfigRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.ChunkingStrategyRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RagProfileRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RuntimeProfileRepository;
import co.ke.emtechhousee.emtr.ai.config.AiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Seeds a default runtime profile and an active index profile from the current
 * {@code application.yml} AI properties, so the admin screens have real data on day one
 * and behaviour is unchanged from the property-driven Phase-1 setup (Section 10.13 step 1).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AiConfigSeeder {

    private final RuntimeProfileRepository runtimeRepo;
    private final AiModelConfigRepository modelRepo;
    private final ChunkingStrategyRepository chunkingRepo;
    private final RagProfileRepository ragProfileRepo;
    private final AiProperties aiProperties;

    @EventListener(ApplicationReadyEvent.class)
    public void seed() {
        if (runtimeRepo.countByCurrentTrue() == 0) {
            RuntimeProfile rt = RuntimeProfile.builder()
                    .version(1)
                    .current(true)
                    .topK(8)
                    .similarityFloor(0.62)
                    .rerankEnabled(false)
                    .rerankModel("")
                    .chatProvider(aiProperties.getChat().getProvider())
                    .chatModel(aiProperties.getChat().getModel())
                    .chatBaseUrl("")
                    .temperature(0.2)
                    .maxOutputTokens(2048)
                    .timeoutMs(30000)
                    .contextWindow(32000)
                    .supportsTools(true)
                    .supportsJsonSchema(true)
                    .supportsStreaming(true)
                    .systemPrompt("You are the ReconMaster assistant. Answer only from the provided context. "
                            + "Cite the source section for every claim. If the context does not contain the answer, "
                            + "say so plainly rather than guessing.")
                    .noAnswerMessage("I couldn't find that in the ReconMaster knowledge base. Try rephrasing, "
                            + "or contact your administrator to add this to the documentation.")
                    .citationsEnabled(true)
                    .historyDepth(6)
                    .rateLimitPerUser(30)
                    .dataResidencyLocalOnly(false)
                    .changedBy("system")
                    .changedAt(LocalDateTime.now())
                    .build();
            runtimeRepo.save(rt);
            log.info("Seeded default runtime profile (v1)");
        }

        if (modelRepo.count() == 0) {
            // Seed ONLY the default embedding model (bge-m3 via Ollama). The LLM and any hosted
            // embedding (e.g. Gemini) are created by the admin at runtime through the UI.
            modelRepo.save(AiModelConfig.builder()
                    .modelType(ModelType.EMBEDDING)
                    .provider(toModelProvider(aiProperties.getEmbedding().getProvider()))
                    .name(aiProperties.getEmbedding().getModel())
                    .baseUrl("")
                    .apiKey("")
                    .dimension(aiProperties.getEmbedding().getDimension())
                    .batchSize(100)
                    .isDefault(true)
                    .active(true)
                    .createdBy("system")
                    .createdAt(LocalDateTime.now())
                    .build());

            log.info("Seeded default embedding model ({}/{} {}d) into the registry",
                    aiProperties.getEmbedding().getProvider(), aiProperties.getEmbedding().getModel(),
                    aiProperties.getEmbedding().getDimension());
        }

        // Seed a default named chunking strategy so RAG profiles have something to reference.
        if (chunkingRepo.count() == 0) {
            ChunkingStrategy cs = ChunkingStrategy.builder()
                    .name("Heading split (H2)")
                    .description("Splits documents on Markdown headings up to level 2. Good default for structured user guides.")
                    .type("HEADING")
                    .params("{\"headingLevel\":2}")
                    .createdBy("system")
                    .createdAt(LocalDateTime.now())
                    .build();
            chunkingRepo.save(cs);
            log.info("Seeded default chunking strategy: {}", cs.getName());
        }

        // NOTE: No RAG profile is auto-seeded. The admin creates the LLM and any hosted embedding
        // model, then composes and activates a RAG profile through the UI.
    }

    /**
     * Convert a provider string from application.yml to the ModelProvider enum.
     * Handles common aliases (e.g., "gemini" -> GOOGLE, "ollama" -> OLLAMA).
     */
    private ModelProvider toModelProvider(String provider) {
        if (provider == null) return ModelProvider.OLLAMA;
        String upper = provider.toUpperCase().trim();
        
        // Handle common aliases
        return switch (upper) {
            case "GEMINI", "GOOGLE", "GOOGLE_GENAI", "GOOGLE-GENAI" -> ModelProvider.GOOGLE;
            case "OLLAMA" -> ModelProvider.OLLAMA;
            case "OPENAI", "OPENAI_COMPATIBLE", "OPENAI-COMPATIBLE" -> ModelProvider.OPENAI;
            case "ANTHROPIC", "CLAUDE" -> ModelProvider.ANTHROPIC;
            case "BEDROCK", "AWS_BEDROCK", "AWS-BEDROCK" -> ModelProvider.BEDROCK;
            case "AZURE", "AZURE_OPENAI", "AZURE-OPENAI" -> ModelProvider.AZURE_OPENAI;
            default -> {
                log.warn("Unknown provider '{}', defaulting to OLLAMA", provider);
                yield ModelProvider.OLLAMA;
            }
        };
    }
}
