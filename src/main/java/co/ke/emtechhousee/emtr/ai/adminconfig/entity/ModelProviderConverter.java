package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.extern.slf4j.Slf4j;

/**
 * JPA converter that maps the {@link ModelProvider} enum to/from its database string, while
 * tolerating provider <em>aliases</em> and legacy values.
 *
 * <p>Historically some rows were persisted with provider strings that are not enum constants
 * (most notably {@code "GEMINI"}, which is Google's product name rather than the enum value
 * {@code GOOGLE}). A plain {@code @Enumerated(EnumType.STRING)} mapping throws
 * {@code IllegalArgumentException: No enum constant ...ModelProvider.GEMINI} while reading such
 * a row, which fails the entire {@code listModels()} query.
 *
 * <p>This converter normalizes those aliases on read (and on write), so:
 * <ul>
 *   <li>the model list loads even when a legacy {@code GEMINI} row exists, and</li>
 *   <li>the row self-heals to {@code GOOGLE} the next time it is saved.</li>
 * </ul>
 *
 * <p>Unknown/blank values fall back to {@link ModelProvider#OLLAMA} (the local, no-auth default)
 * rather than propagating a read failure.
 */
@Converter(autoApply = false)
@Slf4j
public class ModelProviderConverter implements AttributeConverter<ModelProvider, String> {

    @Override
    public String convertToDatabaseColumn(ModelProvider attribute) {
        return attribute == null ? null : attribute.name();
    }

    @Override
    public ModelProvider convertToEntityAttribute(String dbValue) {
        return normalize(dbValue);
    }

    /**
     * Normalize a raw provider string (from the DB or an API request) to a {@link ModelProvider},
     * accepting common aliases. Never throws — unknown values map to {@link ModelProvider#OLLAMA}.
     */
    public static ModelProvider normalize(String raw) {
        if (raw == null || raw.isBlank()) return ModelProvider.OLLAMA;
        String upper = raw.toUpperCase().trim();
        return switch (upper) {
            case "GEMINI", "GOOGLE", "GOOGLE_GENAI", "GOOGLE-GENAI", "GOOGLEGENAI", "VERTEX", "VERTEX_AI" -> ModelProvider.GOOGLE;
            case "OLLAMA" -> ModelProvider.OLLAMA;
            case "OPENAI", "OPEN_AI", "OPENAI_COMPATIBLE", "OPENAI-COMPATIBLE" -> ModelProvider.OPENAI;
            case "ANTHROPIC", "CLAUDE" -> ModelProvider.ANTHROPIC;
            case "BEDROCK", "AWS_BEDROCK", "AWS-BEDROCK" -> ModelProvider.BEDROCK;
            case "AZURE", "AZURE_OPENAI", "AZURE-OPENAI", "AZUREOPENAI" -> ModelProvider.AZURE_OPENAI;
            default -> {
                try {
                    yield ModelProvider.valueOf(upper);
                } catch (IllegalArgumentException e) {
                    log.warn("Unknown model provider '{}', defaulting to OLLAMA", raw);
                    yield ModelProvider.OLLAMA;
                }
            }
        };
    }
}
