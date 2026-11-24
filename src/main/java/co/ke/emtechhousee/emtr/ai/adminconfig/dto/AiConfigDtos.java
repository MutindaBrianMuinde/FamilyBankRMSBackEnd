package co.ke.emtechhousee.emtr.ai.adminconfig.dto;

import java.util.List;

/**
 * Request/response DTOs for the AI Configuration Layer admin API (Section 10).
 * Grouped as nested records to keep the contract in one place.
 */
public final class AiConfigDtos {

    private AiConfigDtos() {}

    // ── Runtime profile (query-time) ───────────────────────────────────────────
    public record RuntimeProfileDto(
            String id,
            int version,
            int topK,
            double similarityFloor,
            boolean rerankEnabled,
            String rerankModel,
            String chatProvider,
            String chatModel,
            String chatBaseUrl,
            double temperature,
            int maxOutputTokens,
            int timeoutMs,
            long contextWindow,
            boolean supportsTools,
            boolean supportsJsonSchema,
            boolean supportsStreaming,
            String systemPrompt,
            String noAnswerMessage,
            boolean citationsEnabled,
            int historyDepth,
            int rateLimitPerUser,
            boolean dataResidencyLocalOnly,
            String changedBy,
            String changedAt) {}

    // ── Model registry ─────────────────────────────────────────────────────────
    public record ModelConfigDto(
            String id,
            String modelType,      // LLM | EMBEDDING | RERANKER | OCR
            String provider,       // OLLAMA | GOOGLE | OPENAI | ANTHROPIC | BEDROCK | AZURE_OPENAI
            String name,
            String baseUrl,
            String apiKey,         // masked or null in responses
            // AWS credentials (for BEDROCK)
            String awsAccessKey,   // masked or null
            String awsSecretKey,   // always masked or null
            String awsSessionToken, // always masked or null
            String awsRegion,
            // Model parameters
            Integer dimension,
            Integer batchSize,
            Boolean useBatchApi,   // Gemini Batch API for embeddings (50% cost, async)
            Double temperature,
            Integer maxOutputTokens,
            Long contextWindow,
            Boolean supportsTools,
            Boolean supportsJsonSchema,
            Boolean supportsStreaming,
            Integer topN,
            boolean isDefault,
            boolean active,
            String createdBy,
            String createdAt,
            boolean activeInRunningProfile) {}

    public record ModelConfigRequest(
            String modelType,
            String provider,       // OLLAMA | GOOGLE | OPENAI | ANTHROPIC | BEDROCK | AZURE_OPENAI
            String name,
            String baseUrl,
            String apiKey,         // raw key, stored encrypted or hashed
            // AWS credentials (for BEDROCK)
            String awsAccessKey,
            String awsSecretKey,
            String awsSessionToken,
            String awsRegion,
            // Model parameters
            Integer dimension,
            Integer batchSize,
            Boolean useBatchApi,   // Gemini Batch API for embeddings (50% cost, async)
            Double temperature,
            Integer maxOutputTokens,
            Long contextWindow,
            Boolean supportsTools,
            Boolean supportsJsonSchema,
            Boolean supportsStreaming,
            Integer topN) {}

    // ── Documents ──────────────────────────────────────────────────────────────
    public record DocumentDto(
            String id,
            String fileName,
            String docId,
            String module,
            String feature,
            String docType,
            String source,
            int version,
            int chunkCount,
            String lastIngested,
            String status) {}

    // ── Overview ───────────────────────────────────────────────────────────────
    public record ProviderStatus(String name, String model, boolean connected, int latencyMs) {}

    public record OverviewDto(
            String activeProfileName,
            String activeProfileStatus,
            long chunkCount,
            long documentCount,
            String lastIngestion,
            long questionsLast7Days,
            double belowFloorPct,
            ProviderStatus chatProvider,
            ProviderStatus embeddingProvider,
            boolean rebuildInFlight,
            String rebuildProfileName,
            int rebuildProgressPct) {}

    // ── Audit ────────────────────────────────────────────────────────────────
    public record AuditDto(String id, String actor, String action, String detail, String when) {}

    // ── Test connection ──────────────────────────────────────────────────────
    public record TestConnectionRequest(
            String id,             // optional: id of an existing model — lets the backend fall back
                                   // to stored credentials when the submitted key is masked/blank
            String type,           // embedding | chat | ocr | (rerank falls back to chat check)
            String provider,       // OLLAMA | GOOGLE | OPENAI | ANTHROPIC | BEDROCK | AZURE_OPENAI
            String model,
            String baseUrl,
            String apiKey,
            String awsAccessKey,
            String awsSecretKey,
            String awsSessionToken,
            String awsRegion,
            Integer dimension) {}

    public record TestConnectionResult(boolean ok, int latencyMs, Integer dimension, String message) {}

    // ── Live model search (admin model form) ───────────────────────────────────
    /**
     * Request for the live "does this model exist for this provider?" lookup. Carries the same
     * credential shape as {@link TestConnectionRequest} (so a masked key + id still resolves to the
     * stored secret) plus the typed {@code query}.
     */
    public record ModelSearchRequest(
            String id,             // optional existing model id — resolves masked/blank secrets
            String provider,       // OLLAMA | GOOGLE | OPENAI | ANTHROPIC | BEDROCK | AZURE_OPENAI
            String baseUrl,
            String apiKey,
            String awsAccessKey,
            String awsSecretKey,
            String awsSessionToken,
            String awsRegion,
            String query) {}       // the model name the user is typing

    /**
     * Result of a model search.
     * @param supported     whether the provider can list models (false → UI stays neutral)
     * @param exists        whether {@code query} exactly matches an available model (case-insensitive)
     * @param matchedModel  the provider's exact id for the match (preserves canonical casing)
     * @param suggestions   up to a handful of models containing the query substring
     * @param message       short human-readable status for the UI (inline)
     * @param fullMessage   full raw provider/network error for a hover tooltip; null when not applicable
     */
    public record ModelSearchResult(
            boolean supported,
            boolean exists,
            String matchedModel,
            List<String> suggestions,
            String message,
            String fullMessage) {}

    // ── Chunk preview ────────────────────────────────────────────────────────
    public record ChunkPreviewRequest(
            String documentId,
            String strategy,
            Integer fixedSize,
            Integer overlap,
            Integer headingLevel,
            String regex,
            Boolean keepDelimiter) {}

    public record ChunkSection(String section, String breadcrumb, int chars, int tokens) {}

    public record ChunkPreviewResult(String strategy, String summary, int count, List<ChunkSection> sections) {}
}
