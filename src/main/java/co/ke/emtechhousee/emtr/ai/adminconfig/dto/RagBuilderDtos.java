package co.ke.emtechhousee.emtr.ai.adminconfig.dto;

/**
 * Request/response DTOs for the named Chunking Strategies and composable RAG Profiles
 * (Section 10.x). Grouped as nested records to keep the contract in one place.
 */
public final class RagBuilderDtos {

    private RagBuilderDtos() {}

    // ── Chunking strategy ───────────────────────────────────────────────────────
    public record ChunkingStrategyDto(
            String id,
            String name,
            String description,
            String type,       // HEADING | FIXED_LENGTH | DELIMITER | RECURSIVE | REGEX
            String params,     // JSON blob
            String createdBy,
            String createdAt,
            String updatedAt) {}

    public record ChunkingStrategyRequest(
            String name,
            String description,
            String type,
            String params) {}

    // ── RAG profile ─────────────────────────────────────────────────────────────

    /**
     * Full read model for a RAG profile. Besides the referenced ids it carries denormalised
     * display fields (model/strategy names) so the list screen needs no extra lookups.
     */
    public record RagProfileDto(
            String id,
            String name,
            String description,
            String embeddingModelId,
            String embeddingModelName,
            String llmModelId,
            String llmModelName,
            String orchestratorLlmModelId,
            String orchestratorLlmModelName,
            boolean rerankEnabled,
            String rerankModelId,
            String rerankModelName,
            String chunkingStrategyId,
            String chunkingStrategyName,
            int topK,
            double similarityFloor,
            String systemPrompt,
            boolean active,
            // Vector lifecycle fields
            String vectorTable,
            Integer embeddingDimension,
            String buildStatus,        // PENDING | READY | BUILDING | FAILED
            String lastBuildAt,
            String buildMessage,
            /** WebSocket topic for migration progress. Subscribe to this when buildStatus is BUILDING. */
            String migrationTopic,
            // Audit
            String createdBy,
            String createdAt,
            String updatedAt,
            String activatedAt) {}

    public record RagProfileRequest(
            String name,
            String description,
            String embeddingModelId,
            String llmModelId,
            String orchestratorLlmModelId,
            boolean rerankEnabled,
            String rerankModelId,
            String chunkingStrategyId,
            Integer topK,
            Double similarityFloor,
            String systemPrompt) {}

    // ── Migration progress (WebSocket updates) ──────────────────────────────────

    /**
     * Real-time migration progress pushed via WebSocket to /topic/ai.migration.{profileId}.
     * The UI can subscribe to this topic to show live progress during profile activation.
     */
    public record MigrationProgress(
            String profileId,
            String profileName,
            String status,           // STARTED | STAGE_1 | STAGE_2 | STAGE_3 | STAGE_4 | STAGE_5 | COMPLETED | FAILED
            int stage,               // 0-5 (0=started, 5=complete)
            int totalStages,         // Always 5
            int percent,             // 0-100
            String stageName,        // Human-readable stage name
            String message,          // Detailed status message
            String targetTable,      // The new vector table being built
            int docsTotal,           // Total documents to process
            int docsProcessed,       // Documents processed so far
            int chunksEmbedded,      // Chunks embedded so far
            long elapsedMs,          // Time elapsed since start
            String error             // Error message if FAILED, null otherwise
    ) {
        // Convenience factory methods
        public static MigrationProgress started(String profileId, String profileName, String targetTable) {
            return new MigrationProgress(profileId, profileName, "STARTED", 0, 5, 0,
                    "Starting migration", "Initializing migration...", targetTable, 0, 0, 0, 0, null);
        }

        public static MigrationProgress stage(String profileId, String profileName, int stage, String stageName,
                                              String message, int percent, String targetTable,
                                              int docsTotal, int docsProcessed, int chunksEmbedded, long elapsedMs) {
            return new MigrationProgress(profileId, profileName, "STAGE_" + stage, stage, 5, percent,
                    stageName, message, targetTable, docsTotal, docsProcessed, chunksEmbedded, elapsedMs, null);
        }

        public static MigrationProgress completed(String profileId, String profileName, String targetTable,
                                                   int docsTotal, int docsProcessed, int chunksEmbedded, long elapsedMs) {
            return new MigrationProgress(profileId, profileName, "COMPLETED", 5, 5, 100,
                    "Migration complete", "Profile activated successfully", targetTable,
                    docsTotal, docsProcessed, chunksEmbedded, elapsedMs, null);
        }

        public static MigrationProgress failed(String profileId, String profileName, String targetTable,
                                                String error, long elapsedMs) {
            return new MigrationProgress(profileId, profileName, "FAILED", 0, 5, 0,
                    "Migration failed", error, targetTable, 0, 0, 0, elapsedMs, error);
        }
    }
}
