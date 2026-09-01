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

    // ── Index profile (ingest-time) ────────────────────────────────────────────
    public record IndexProfileDto(
            String id,
            String name,
            String status,
            String embeddingProvider,
            String embeddingModel,
            String embeddingBaseUrl,
            int dimension,
            int batchSize,
            String chunkingStrategy,
            String chunkingParams,
            String vectorTable,
            int chunkCount,
            String createdBy,
            String createdAt,
            String promotedAt,
            String retiredAt) {}

    /**
     * Returned by the build endpoint. Carries the profile plus the STOMP topic the UI should
     * subscribe to for live rebuild progress ({@code /topic/ai.rebuild.{profileId}}).
     */
    public record BuildProfileResponse(
            IndexProfileDto profile,
            String rebuildTopic) {}

    public record CreateIndexProfileRequest(
            String name,
            String embeddingProvider,
            String embeddingModel,
            String embeddingBaseUrl,
            int dimension,
            int batchSize,
            String chunkingStrategy,
            String chunkingParams) {}

    // ── Model registry ─────────────────────────────────────────────────────────
    public record ModelConfigDto(
            String id,
            String modelType,      // LLM | EMBEDDING | RERANKER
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
            String createdAt) {}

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
            String type,           // embedding | chat | (rerank falls back to chat check)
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
