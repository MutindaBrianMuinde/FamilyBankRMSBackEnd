package co.ke.emtechhousee.emtr.ai.adminconfig.ingestion;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTOs for the PLAN/CONFIRM/EMBED/COMMIT ingestion flow.
 * 
 * <p>The plan phase parses files and compares with existing DB state to determine
 * what needs to be embedded (new/changed) vs skipped (unchanged) vs removed (deleted sections).
 */
public class IngestionPlanDtos {

    // ══════════════════════════════════════════════════════════════════════════
    // Enums
    // ══════════════════════════════════════════════════════════════════════════

    /** Document-level status after comparing with DB */
    public enum DocumentStatus {
        /** Document doesn't exist in DB - full embed required */
        NEW,
        /** Document exists and has changes - partial re-embed */
        EXISTS_WITH_CHANGES,
        /** Document exists and is identical - skip entirely */
        UNCHANGED,
        /** File couldn't be parsed */
        PARSE_ERROR
    }

    /** Chunk-level action to take during ingestion */
    public enum ChunkAction {
        /** New section - embed and insert */
        NEW_EMBED,
        /** Existing section with changed content - re-embed and update */
        RE_EMBED,
        /** Existing section unchanged - skip embedding */
        SKIP,
        /** Section was removed from file - mark inactive, delete vector */
        REMOVE
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Request DTOs
    // ══════════════════════════════════════════════════════════════════════════

    /** Input for a single file in the plan request */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanFileInput {
        private String fileName;
        private String docType;
        private String content;  // File content as string (parsed from MultipartFile)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Response DTOs
    // ══════════════════════════════════════════════════════════════════════════

    /** Full plan response returned to the UI */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class IngestionPlanResponse {
        private String planId;
        private List<DocumentPlan> documents;
        
        // Summary stats
        private int totalDocuments;
        private int newDocuments;
        private int existingWithChanges;
        private int unchangedDocuments;
        private int parseErrors;
        
        // Chunk-level stats
        private int totalChunks;
        private int chunksToEmbed;      // NEW_EMBED + RE_EMBED
        private int chunksToSkip;       // SKIP
        private int chunksToRemove;     // REMOVE
        
        // Token estimate (rough: ~1 token per 4 chars, embedding models vary)
        private long estimatedTokensToEmbed;
        private long estimatedTokensSaved;
    }

    /** Plan for a single document */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DocumentPlan {
        private String fileName;
        private String docId;
        private String docType;
        private DocumentStatus status;
        private String message;  // Error message if PARSE_ERROR, or summary
        
        // Existing document info (if exists)
        private boolean exists;
        private String existingFileHash;
        private int existingChunkCount;
        
        // Plan details
        private int chunksToEmbed;      // NEW_EMBED + RE_EMBED
        private int chunksToSkip;       // SKIP (unchanged)
        private int chunksToRemove;     // REMOVE (sections deleted)
        private int totalChunksInFile;  // Total chunks parsed from file
        
        // Token estimate for this document
        private long estimatedTokens;
        private long tokensSaved;
        
        // Detailed chunk-level plan (for UI expansion)
        private List<ChunkPlan> chunks;
    }

    /** Plan for a single chunk/section */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChunkPlan {
        private String section;         // H2 heading
        private ChunkAction action;
        private String reason;          // Human-readable reason for the action
        
        // For RE_EMBED: what changed
        private String oldHash;
        private String newHash;
        
        // Size info for token estimation
        private int contentLength;
        private int estimatedTokens;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Stored Plan (for confirm phase)
    // ══════════════════════════════════════════════════════════════════════════

    /** 
     * Stored plan that lives between plan and confirm phases.
     * Kept in memory (with TTL) since plans are short-lived.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StoredPlan {
        private String planId;
        private String actor;
        private long createdAt;
        private List<StoredDocumentPlan> documents;
    }

    /** Stored document plan with parsed content ready for embedding */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StoredDocumentPlan {
        private String fileName;
        private String docId;
        private String docType;
        private String fileHash;
        private DocumentStatus status;

        /** Full raw file content, persisted to the KB file store on confirm so the corpus
         *  can be re-ingested later without user re-upload. */
        private String fileContent;

        // Parsed chunks with their planned actions
        private List<StoredChunkPlan> chunks;
    }

    /** Stored chunk plan with content ready for embedding */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StoredChunkPlan {
        private String section;
        private ChunkAction action;
        private String contentHash;
        
        // Content for embedding (only present for NEW_EMBED and RE_EMBED)
        private String rawContent;
        private String embedContent;
        
        // For REMOVE: the existing vector ID to delete
        private String existingVectorId;
    }
}
