package co.ke.emtechhousee.emtr.ai.adminconfig.ingestion;

import co.ke.emtechhousee.emtr.ai.adminconfig.ingestion.IngestionPlanDtos.*;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbDocumentRegistry;
import co.ke.emtechhousee.emtr.ai.knowledgebase.model.ChunkDocument;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbDocumentRegistryRepository;
import co.ke.emtechhousee.emtr.ai.knowledgebase.service.MarkdownChunker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Service for the PLAN phase of ingestion.
 * 
 * <p>Parses files, computes hashes, compares with existing DB state, and builds
 * a detailed plan showing what needs to be embedded vs skipped vs removed.
 * 
 * <p>Plans are stored in memory with a TTL for the confirm phase.
 * 
 * <p>Progress is pushed via WebSocket to {@code /topic/ai.plan.{planId}} so the
 * UI can show real-time analysis progress without polling.
 */
@Service
@Slf4j
public class IngestionPlanService {

    private final KbDocumentRegistryRepository docRegistry;
    private final KbChunkRegistryRepository chunkRegistry;
    private final MarkdownChunker chunker;
    private final SimpMessagingTemplate messagingTemplate;

    /** WebSocket topic for plan phase progress */
    static final String PLAN_TOPIC_PREFIX = "/topic/ai.plan.";

    /** In-memory store for plans awaiting confirmation. Key = planId */
    private final Map<String, StoredPlan> pendingPlans = new ConcurrentHashMap<>();

    /** Plan TTL: 10 minutes */
    private static final long PLAN_TTL_MS = 10 * 60 * 1000;

    private static final Set<String> TEXT_EXT = Set.of("md", "markdown", "txt");

    public IngestionPlanService(KbDocumentRegistryRepository docRegistry,
                                 KbChunkRegistryRepository chunkRegistry,
                                 MarkdownChunker chunker,
                                 SimpMessagingTemplate messagingTemplate) {
        this.docRegistry = docRegistry;
        this.chunkRegistry = chunkRegistry;
        this.chunker = chunker;
        this.messagingTemplate = messagingTemplate;
    }

    /**
     * Creates an ingestion plan for the given files without performing any embedding.
     * 
     * @param files    Uploaded files to analyze
     * @param docTypes Document types aligned by index with files
     * @param actor    Username performing the upload
     * @return Plan showing what would be embedded/skipped/removed
     */
    public IngestionPlanResponse createPlan(List<MultipartFile> files, List<String> docTypes, String actor) {
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    INGESTION PLAN PHASE STARTED                          ║");
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
        log.info("→ Actor: {}", actor);
        log.info("→ Files to analyze: {}", files.size());
        
        cleanupExpiredPlans();

        String planId = UUID.randomUUID().toString();
        log.info("→ Generated planId: {}", planId);
        
        List<DocumentPlan> documentPlans = new ArrayList<>();
        List<StoredDocumentPlan> storedDocPlans = new ArrayList<>();

        int totalNew = 0, totalChanged = 0, totalUnchanged = 0, totalErrors = 0;
        int totalChunksToEmbed = 0, totalChunksToSkip = 0, totalChunksToRemove = 0;
        long totalTokensToEmbed = 0, totalTokensSaved = 0;

        // Push initial status
        publishPlanProgress(planId, "ANALYZING", 0, files.size(), "Starting analysis...");

        for (int i = 0; i < files.size(); i++) {
            MultipartFile file = files.get(i);
            String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "unnamed";
            String docType = (docTypes != null && i < docTypes.size()) 
                    ? normalizeDocType(docTypes.get(i)) : "user_guide";
            
            log.info("┌─────────────────────────────────────────────────────────────────────────┐");
            log.info("│ Analyzing file {}/{}: {}", i + 1, files.size(), fileName);
            log.info("│ DocType: {}, Size: {} bytes", docType, file.getSize());
            log.info("└─────────────────────────────────────────────────────────────────────────┘");
            
            // Push per-file progress
            publishPlanProgress(planId, "ANALYZING", i, files.size(), "Analyzing: " + fileName);
            
            DocumentPlanResult result = analyzeDocument(file, docType);
            documentPlans.add(result.plan);
            
            if (result.storedPlan != null) {
                storedDocPlans.add(result.storedPlan);
            }

            // Aggregate stats
            switch (result.plan.getStatus()) {
                case NEW -> {
                    totalNew++;
                    log.info("  ✓ Status: NEW - {} chunk(s) to embed", result.plan.getChunksToEmbed());
                }
                case EXISTS_WITH_CHANGES -> {
                    totalChanged++;
                    log.info("  ⚠ Status: EXISTS_WITH_CHANGES - {} to embed, {} to skip, {} to remove",
                            result.plan.getChunksToEmbed(), result.plan.getChunksToSkip(), result.plan.getChunksToRemove());
                }
                case UNCHANGED -> {
                    totalUnchanged++;
                    log.info("  ○ Status: UNCHANGED - all {} chunk(s) will be skipped", result.plan.getChunksToSkip());
                }
                case PARSE_ERROR -> {
                    totalErrors++;
                    log.warn("  ✗ Status: PARSE_ERROR - {}", result.plan.getMessage());
                }
            }
            
            totalChunksToEmbed += result.plan.getChunksToEmbed();
            totalChunksToSkip += result.plan.getChunksToSkip();
            totalChunksToRemove += result.plan.getChunksToRemove();
            totalTokensToEmbed += result.plan.getEstimatedTokens();
            totalTokensSaved += result.plan.getTokensSaved();
        }

        // Store the plan for the confirm phase
        StoredPlan storedPlan = StoredPlan.builder()
                .planId(planId)
                .actor(actor)
                .createdAt(System.currentTimeMillis())
                .documents(storedDocPlans)
                .build();
        pendingPlans.put(planId, storedPlan);
        log.info("→ Plan stored in memory (TTL: 10 minutes)");

        int totalChunks = totalChunksToEmbed + totalChunksToSkip + totalChunksToRemove;

        IngestionPlanResponse response = IngestionPlanResponse.builder()
                .planId(planId)
                .documents(documentPlans)
                .totalDocuments(files.size())
                .newDocuments(totalNew)
                .existingWithChanges(totalChanged)
                .unchangedDocuments(totalUnchanged)
                .parseErrors(totalErrors)
                .totalChunks(totalChunks)
                .chunksToEmbed(totalChunksToEmbed)
                .chunksToSkip(totalChunksToSkip)
                .chunksToRemove(totalChunksToRemove)
                .estimatedTokensToEmbed(totalTokensToEmbed)
                .estimatedTokensSaved(totalTokensSaved)
                .build();

        // Push completion
        publishPlanProgress(planId, "COMPLETE", files.size(), files.size(), "Analysis complete");

        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    INGESTION PLAN PHASE COMPLETE                         ║");
        log.info("╠══════════════════════════════════════════════════════════════════════════╣");
        log.info("║ Summary:                                                                 ║");
        log.info("║   Documents: {} total ({} new, {} changed, {} unchanged, {} errors)      ",
                files.size(), totalNew, totalChanged, totalUnchanged, totalErrors);
        log.info("║   Chunks: {} to embed, {} to skip, {} to remove                          ",
                totalChunksToEmbed, totalChunksToSkip, totalChunksToRemove);
        log.info("║   Tokens: ~{} to embed, ~{} saved by skipping                            ",
                totalTokensToEmbed, totalTokensSaved);
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");

        return response;
    }

    /**
     * Retrieves a stored plan for the confirm phase.
     */
    public Optional<StoredPlan> getPlan(String planId) {
        log.debug("→ Retrieving plan: {}", planId);
        cleanupExpiredPlans();
        Optional<StoredPlan> plan = Optional.ofNullable(pendingPlans.get(planId));
        if (plan.isPresent()) {
            log.debug("  ✓ Plan found with {} document(s)", plan.get().getDocuments().size());
        } else {
            log.warn("  ✗ Plan not found or expired: {}", planId);
        }
        return plan;
    }

    /**
     * Removes a plan after it's been executed or cancelled.
     */
    public void removePlan(String planId) {
        log.debug("→ Removing plan: {}", planId);
        pendingPlans.remove(planId);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // WebSocket Progress Publishing
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Payload sent to the plan progress WebSocket topic.
     */
    public record PlanProgress(
            String planId,
            String status,
            int filesAnalyzed,
            int filesTotal,
            String message
    ) {}

    private void publishPlanProgress(String planId, String status, int filesAnalyzed, int filesTotal, String message) {
        try {
            PlanProgress progress = new PlanProgress(planId, status, filesAnalyzed, filesTotal, message);
            messagingTemplate.convertAndSend(PLAN_TOPIC_PREFIX + planId, progress);
            log.trace("  → Published plan progress: {} ({}/{})", status, filesAnalyzed, filesTotal);
        } catch (Exception e) {
            log.warn("Could not push plan progress for {}: {}", planId, e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Internal Analysis
    // ══════════════════════════════════════════════════════════════════════════

    private record DocumentPlanResult(DocumentPlan plan, StoredDocumentPlan storedPlan) {}

    private DocumentPlanResult analyzeDocument(MultipartFile file, String docType) {
        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "unnamed";
        
        // Validate file type
        String ext = extension(fileName);
        if (!TEXT_EXT.contains(ext)) {
            log.warn("  → Unsupported file type: .{}", ext);
            DocumentPlan plan = DocumentPlan.builder()
                    .fileName(fileName)
                    .docType(docType)
                    .status(DocumentStatus.PARSE_ERROR)
                    .message("Unsupported file type: ." + ext + ". Only .md, .markdown, .txt are supported.")
                    .exists(false)
                    .chunks(List.of())
                    .build();
            return new DocumentPlanResult(plan, null);
        }

        // Read file content
        String content;
        try {
            content = new String(file.getBytes(), StandardCharsets.UTF_8);
            log.debug("  → Read {} characters from file", content.length());
        } catch (Exception e) {
            log.error("  → Failed to read file: {}", e.getMessage());
            DocumentPlan plan = DocumentPlan.builder()
                    .fileName(fileName)
                    .docType(docType)
                    .status(DocumentStatus.PARSE_ERROR)
                    .message("Failed to read file: " + e.getMessage())
                    .exists(false)
                    .chunks(List.of())
                    .build();
            return new DocumentPlanResult(plan, null);
        }

        // Derive docId (same logic as IngestionJobService)
        String baseName = stripExtension(fileName);
        String docId = "client/" + slug(baseName);
        String fileHash = sha256(content);
        log.debug("  → DocId: {}", docId);
        log.debug("  → File hash: {}...", fileHash.substring(0, 16));

        // Parse into chunks
        log.debug("  → Parsing into chunks...");
        List<ChunkDocument> parsedChunks = chunker.chunk(content, docId + ".md");
        if (parsedChunks.isEmpty()) {
            log.debug("  → No markdown sections found, using fallback split");
            parsedChunks = fallbackSplit(content, docId, docType);
        }

        if (parsedChunks.isEmpty()) {
            log.warn("  → No content to ingest - file is empty");
            DocumentPlan plan = DocumentPlan.builder()
                    .fileName(fileName)
                    .docId(docId)
                    .docType(docType)
                    .status(DocumentStatus.PARSE_ERROR)
                    .message("No content to ingest - file appears to be empty or has no sections.")
                    .exists(false)
                    .chunks(List.of())
                    .build();
            return new DocumentPlanResult(plan, null);
        }
        log.debug("  → Parsed into {} chunk(s)", parsedChunks.size());

        // Check if document exists in registry
        log.debug("  → Checking document registry...");
        Optional<KbDocumentRegistry> existingDoc = docRegistry.findByDocId(docId);
        List<KbChunkRegistry> existingChunks = chunkRegistry.findByDocIdAndActiveTrue(docId);
        Map<String, KbChunkRegistry> existingBySection = existingChunks.stream()
                .collect(Collectors.toMap(KbChunkRegistry::getSection, c -> c, (a, b) -> a));

        boolean docExists = existingDoc.isPresent();
        String existingFileHash = existingDoc.map(KbDocumentRegistry::getFileHash).orElse(null);
        
        if (docExists) {
            log.debug("  → Document EXISTS in registry with {} active chunk(s)", existingChunks.size());
            log.debug("  → Existing file hash: {}...", existingFileHash != null ? existingFileHash.substring(0, 16) : "null");
        } else {
            log.debug("  → Document is NEW (not in registry)");
        }

        // Quick check: if file hash matches exactly, entire document is unchanged
        if (docExists && fileHash.equals(existingFileHash)) {
            log.info("  → FILE HASH MATCH - entire document unchanged (fast path)");
            DocumentPlan plan = DocumentPlan.builder()
                    .fileName(fileName)
                    .docId(docId)
                    .docType(docType)
                    .status(DocumentStatus.UNCHANGED)
                    .message("File is identical to existing version - no changes needed.")
                    .exists(true)
                    .existingFileHash(existingFileHash)
                    .existingChunkCount(existingChunks.size())
                    .chunksToEmbed(0)
                    .chunksToSkip(existingChunks.size())
                    .chunksToRemove(0)
                    .totalChunksInFile(parsedChunks.size())
                    .estimatedTokens(0)
                    .tokensSaved(estimateTokens(parsedChunks))
                    .chunks(existingChunks.stream()
                            .map(c -> ChunkPlan.builder()
                                    .section(c.getSection())
                                    .action(ChunkAction.SKIP)
                                    .reason("unchanged")
                                    .build())
                            .toList())
                    .build();
            return new DocumentPlanResult(plan, null);  // No stored plan needed for unchanged docs
        }

        // Detailed chunk-level comparison
        log.debug("  → File hash differs or doc is new - comparing {} chunk(s)...", parsedChunks.size());
        List<ChunkPlan> chunkPlans = new ArrayList<>();
        List<StoredChunkPlan> storedChunks = new ArrayList<>();
        Set<String> newSections = new HashSet<>();

        int chunksToEmbed = 0, chunksToSkip = 0;
        long tokensToEmbed = 0, tokensSaved = 0;

        for (ChunkDocument chunk : parsedChunks) {
            String section = chunk.getSection();
            String chunkHash = sha256(chunk.getRawContent());
            int tokenEstimate = estimateTokens(chunk.getRawContent());
            newSections.add(section);

            KbChunkRegistry existing = existingBySection.get(section);

            if (existing == null) {
                // New section
                log.trace("    → Section '{}': NEW (not in registry)", section);
                chunkPlans.add(ChunkPlan.builder()
                        .section(section)
                        .action(ChunkAction.NEW_EMBED)
                        .reason("new section")
                        .newHash(chunkHash)
                        .contentLength(chunk.getRawContent().length())
                        .estimatedTokens(tokenEstimate)
                        .build());
                storedChunks.add(StoredChunkPlan.builder()
                        .section(section)
                        .action(ChunkAction.NEW_EMBED)
                        .contentHash(chunkHash)
                        .rawContent(chunk.getRawContent())
                        .embedContent(chunk.getEmbedContent())
                        .build());
                chunksToEmbed++;
                tokensToEmbed += tokenEstimate;

            } else if (!chunkHash.equals(existing.getContentHash())) {
                // Section exists but content changed
                log.trace("    → Section '{}': CHANGED (hash mismatch)", section);
                log.trace("      Old: {}..., New: {}...", 
                        existing.getContentHash().substring(0, 16), chunkHash.substring(0, 16));
                chunkPlans.add(ChunkPlan.builder()
                        .section(section)
                        .action(ChunkAction.RE_EMBED)
                        .reason("content changed")
                        .oldHash(existing.getContentHash())
                        .newHash(chunkHash)
                        .contentLength(chunk.getRawContent().length())
                        .estimatedTokens(tokenEstimate)
                        .build());
                storedChunks.add(StoredChunkPlan.builder()
                        .section(section)
                        .action(ChunkAction.RE_EMBED)
                        .contentHash(chunkHash)
                        .rawContent(chunk.getRawContent())
                        .embedContent(chunk.getEmbedContent())
                        .existingVectorId(existing.getVectorId() != null ? existing.getVectorId().toString() : null)
                        .build());
                chunksToEmbed++;
                tokensToEmbed += tokenEstimate;

            } else {
                // Section unchanged
                log.trace("    → Section '{}': UNCHANGED (hash match)", section);
                chunkPlans.add(ChunkPlan.builder()
                        .section(section)
                        .action(ChunkAction.SKIP)
                        .reason("unchanged")
                        .contentLength(chunk.getRawContent().length())
                        .estimatedTokens(tokenEstimate)
                        .build());
                storedChunks.add(StoredChunkPlan.builder()
                        .section(section)
                        .action(ChunkAction.SKIP)
                        .contentHash(chunkHash)
                        .build());
                chunksToSkip++;
                tokensSaved += tokenEstimate;
            }
        }

        // Find removed sections (in DB but not in new file)
        int chunksToRemove = 0;
        for (KbChunkRegistry existing : existingChunks) {
            if (!newSections.contains(existing.getSection())) {
                log.trace("    → Section '{}': REMOVED (no longer in file)", existing.getSection());
                chunkPlans.add(ChunkPlan.builder()
                        .section(existing.getSection())
                        .action(ChunkAction.REMOVE)
                        .reason("section removed from document")
                        .build());
                storedChunks.add(StoredChunkPlan.builder()
                        .section(existing.getSection())
                        .action(ChunkAction.REMOVE)
                        .existingVectorId(existing.getVectorId() != null ? existing.getVectorId().toString() : null)
                        .build());
                chunksToRemove++;
            }
        }

        // Determine document status
        DocumentStatus status;
        String message;
        if (!docExists) {
            status = DocumentStatus.NEW;
            message = "New document - " + chunksToEmbed + " chunk(s) to embed.";
        } else if (chunksToEmbed > 0 || chunksToRemove > 0) {
            status = DocumentStatus.EXISTS_WITH_CHANGES;
            message = "Document has changes - " + chunksToEmbed + " chunk(s) to embed, " 
                    + chunksToSkip + " unchanged, " + chunksToRemove + " to remove.";
        } else {
            status = DocumentStatus.UNCHANGED;
            message = "Document is unchanged - all " + chunksToSkip + " chunk(s) will be skipped.";
        }

        log.debug("  → Chunk comparison complete: {} NEW_EMBED, {} RE_EMBED, {} SKIP, {} REMOVE",
                (int) chunkPlans.stream().filter(c -> c.getAction() == ChunkAction.NEW_EMBED).count(),
                (int) chunkPlans.stream().filter(c -> c.getAction() == ChunkAction.RE_EMBED).count(),
                chunksToSkip, chunksToRemove);

        DocumentPlan plan = DocumentPlan.builder()
                .fileName(fileName)
                .docId(docId)
                .docType(docType)
                .status(status)
                .message(message)
                .exists(docExists)
                .existingFileHash(existingFileHash)
                .existingChunkCount(existingChunks.size())
                .chunksToEmbed(chunksToEmbed)
                .chunksToSkip(chunksToSkip)
                .chunksToRemove(chunksToRemove)
                .totalChunksInFile(parsedChunks.size())
                .estimatedTokens(tokensToEmbed)
                .tokensSaved(tokensSaved)
                .chunks(chunkPlans)
                .build();

        StoredDocumentPlan storedDocPlan = StoredDocumentPlan.builder()
                .fileName(fileName)
                .docId(docId)
                .docType(docType)
                .fileHash(fileHash)
                .status(status)
                .fileContent(content)
                .chunks(storedChunks)
                .build();

        return new DocumentPlanResult(plan, storedDocPlan);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private void cleanupExpiredPlans() {
        long now = System.currentTimeMillis();
        int before = pendingPlans.size();
        pendingPlans.entrySet().removeIf(e -> now - e.getValue().getCreatedAt() > PLAN_TTL_MS);
        int removed = before - pendingPlans.size();
        if (removed > 0) {
            log.debug("→ Cleaned up {} expired plan(s)", removed);
        }
    }

    private String normalizeDocType(String docType) {
        if (docType == null || docType.isBlank()) return "user_guide";
        String normalized = docType.trim().toLowerCase().replace("-", "_");
        return Set.of("user_guide", "technical").contains(normalized) ? normalized : "user_guide";
    }

    private String extension(String name) {
        int i = name.lastIndexOf('.');
        return i >= 0 ? name.substring(i + 1).toLowerCase() : "";
    }

    private String stripExtension(String name) {
        int i = name.lastIndexOf('.');
        return i >= 0 ? name.substring(0, i) : name;
    }

    private String slug(String s) {
        return s.trim().toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private static String sha256(String text) {
        try {
            // Normalize: trim, normalize line endings
            String normalized = text.trim().replace("\r\n", "\n").replace("\r", "\n");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    /** Rough token estimate: ~4 chars per token for English text */
    private int estimateTokens(String content) {
        return content.length() / 4;
    }

    private long estimateTokens(List<ChunkDocument> chunks) {
        return chunks.stream().mapToLong(c -> estimateTokens(c.getRawContent())).sum();
    }

    /** Simple fixed-size splitter for plain text without markdown headings */
    private List<ChunkDocument> fallbackSplit(String content, String docId, String docType) {
        List<ChunkDocument> out = new ArrayList<>();
        String text = content.trim();
        if (text.isEmpty()) return out;
        int size = 1200;
        int part = 1;
        for (int start = 0; start < text.length(); start += size, part++) {
            String body = text.substring(start, Math.min(text.length(), start + size));
            String section = "Part " + part;
            Map<String, Object> meta = new HashMap<>();
            meta.put("doc_id", docId);
            meta.put("section", section);
            meta.put("source", "client");
            meta.put("doc_type", docType);
            out.add(ChunkDocument.builder()
                    .docId(docId)
                    .section(section)
                    .rawContent(body)
                    .embedContent(docId + " > " + section + "\n\n" + body)
                    .metadata(meta)
                    .build());
        }
        return out;
    }
}
