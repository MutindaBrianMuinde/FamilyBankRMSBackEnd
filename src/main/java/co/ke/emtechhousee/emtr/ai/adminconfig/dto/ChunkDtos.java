package co.ke.emtechhousee.emtr.ai.adminconfig.dto;

import java.util.List;

/**
 * DTOs for document chunk operations - view, edit, delete.
 * Supports the admin UI chunk viewer with expand animation.
 */
public final class ChunkDtos {

    private ChunkDtos() {}

    // ── Chunk summary (list view) ──────────────────────────────────────────────
    /**
     * Summary info for a chunk shown in the document's expanded section viewer.
     */
    public record ChunkSummaryDto(
            String id,                // KbChunkRegistry.id (UUID)
            String section,           // H2 heading text
            int contentLength,        // chars in the original content
            String contentHash,       // for change detection display
            String lastIngested,      // formatted date
            boolean active            // whether chunk is active
    ) {}

    // ── Chunk detail (modal view) ──────────────────────────────────────────────
    /**
     * Full chunk details for the modal view, including editable content.
     */
    public record ChunkDetailDto(
            String id,                // KbChunkRegistry.id (UUID)
            String docId,             // parent document ID
            String section,           // H2 heading text
            String content,           // actual chunk content from vector_store
            int contentLength,        // chars
            String contentHash,       // SHA-256 of normalized content
            String vectorId,          // UUID of vector_store row
            String embeddingModel,    // model used for embedding
            int embeddingDim,         // embedding dimension
            String lastIngested,      // formatted date
            boolean active            // whether chunk is active
    ) {}

    // ── Chunk update request ───────────────────────────────────────────────────
    /**
     * Request to update a chunk's content. Triggers re-embedding.
     */
    public record ChunkUpdateRequest(
            String content            // new content to replace existing
    ) {}

    // ── Chunk update response ──────────────────────────────────────────────────
    /**
     * Response after updating a chunk.
     */
    public record ChunkUpdateResponse(
            String id,
            String message,
            String newContentHash,
            String newVectorId,
            String lastIngested
    ) {}

    // ── Document chunks response ───────────────────────────────────────────────
    /**
     * Response for getting all chunks of a document.
     */
    public record DocumentChunksResponse(
            String docId,
            String fileName,
            String docType,
            int totalChunks,
            int activeChunks,
            List<ChunkSummaryDto> chunks
    ) {}

    // ── Delete response ────────────────────────────────────────────────────────
    public record DeleteResponse(
            String message,
            int chunksDeleted,
            int vectorsDeleted
    ) {}
}
