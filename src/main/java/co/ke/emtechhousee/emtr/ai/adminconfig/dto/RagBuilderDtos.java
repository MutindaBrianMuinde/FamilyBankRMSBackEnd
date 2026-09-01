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
            boolean rerankEnabled,
            String rerankModelId,
            String rerankModelName,
            String chunkingStrategyId,
            String chunkingStrategyName,
            int topK,
            double similarityFloor,
            String systemPrompt,
            boolean active,
            String createdBy,
            String createdAt,
            String updatedAt,
            String activatedAt) {}

    public record RagProfileRequest(
            String name,
            String description,
            String embeddingModelId,
            String llmModelId,
            boolean rerankEnabled,
            String rerankModelId,
            String chunkingStrategyId,
            Integer topK,
            Double similarityFloor,
            String systemPrompt) {}
}
