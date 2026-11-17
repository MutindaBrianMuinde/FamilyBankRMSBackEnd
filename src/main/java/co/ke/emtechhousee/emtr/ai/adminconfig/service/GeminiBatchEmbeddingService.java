package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiModelConfigRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.GeminiBatchJobRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service for managing Gemini Batch API embedding operations.
 *
 * <p>This service handles the full lifecycle of batch embedding jobs:
 * <ol>
 *   <li>Creating batch requests from document chunks</li>
 *   <li>Submitting jobs to Google's Batch API</li>
 *   <li>Polling for job completion</li>
 *   <li>Retrieving and processing results</li>
 *   <li>Publishing progress updates via WebSocket</li>
 * </ol>
 *
 * <h3>Gemini Batch API Benefits</h3>
 * <ul>
 *   <li>50% cost reduction vs real-time API</li>
 *   <li>Up to 1M rows per batch job</li>
 *   <li>Higher rate limits</li>
 *   <li>Target turnaround: 24 hours (usually much faster)</li>
 * </ul>
 *
 * @see <a href="https://ai.google.dev/gemini-api/docs/batch-api">Gemini Batch API Docs</a>
 */
@Service
@Slf4j
public class GeminiBatchEmbeddingService {

    private static final String GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta";
    private static final String BATCH_TOPIC_PREFIX = "/topic/ai.batch.";
    
    /** Minimum interval between polls (seconds) */
    private static final int POLL_INTERVAL_SECONDS = 30;
    
    /** Maximum polls before giving up */
    private static final int MAX_POLL_COUNT = 2880; // 24 hours at 30s intervals

    private final GeminiBatchJobRepository batchJobRepo;
    private final AiModelConfigRepository modelConfigRepo;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;
    private final org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    private final co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository chunkRegistry;
    private final co.ke.emtechhousee.emtr.ai.adminconfig.repository.RagProfileRepository profileRepo;

    /** In-memory cache of pending embeddings waiting for batch results */
    private final Map<UUID, BatchEmbeddingContext> pendingContexts = new ConcurrentHashMap<>();

    public GeminiBatchEmbeddingService(
            GeminiBatchJobRepository batchJobRepo,
            AiModelConfigRepository modelConfigRepo,
            SimpMessagingTemplate messagingTemplate,
            ObjectMapper objectMapper,
            @Qualifier("aiRestTemplate") RestTemplate restTemplate,
            org.springframework.jdbc.core.JdbcTemplate jdbcTemplate,
            co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository chunkRegistry,
            co.ke.emtechhousee.emtr.ai.adminconfig.repository.RagProfileRepository profileRepo) {
        this.batchJobRepo = batchJobRepo;
        this.modelConfigRepo = modelConfigRepo;
        this.messagingTemplate = messagingTemplate;
        this.objectMapper = objectMapper;
        this.restTemplate = restTemplate;
        this.jdbcTemplate = jdbcTemplate;
        this.chunkRegistry = chunkRegistry;
        this.profileRepo = profileRepo;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PUBLIC API
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Context for a batch embedding operation, holding the chunks and callbacks.
     */
    public record BatchEmbeddingContext(
            String ingestionJobId,
            String docId,
            List<ChunkToEmbed> chunks,
            UUID modelConfigId
    ) {}

    /**
     * A chunk waiting to be embedded.
     */
    public record ChunkToEmbed(
            String key,           // Unique key for matching response to request
            String vectorId,      // Pre-generated vector ID for storage
            String content,       // Text content to embed
            Map<String, Object> metadata
    ) {}

    /**
     * Result of a batch embedding operation.
     */
    public record BatchEmbeddingResult(
            String key,
            String vectorId,
            float[] embedding,
            String error
    ) {}

    /**
     * Checks if the active embedding model is configured to use Batch API.
     *
     * @param modelConfigId The model configuration ID to check
     * @return true if Batch API should be used
     */
    public boolean shouldUseBatchApi(UUID modelConfigId) {
        if (modelConfigId == null) return false;
        
        return modelConfigRepo.findById(modelConfigId)
                .map(config -> 
                    config.getProvider() == ModelProvider.GOOGLE &&
                    config.getModelType() == ModelType.EMBEDDING &&
                    Boolean.TRUE.equals(config.getUseBatchApi()))
                .orElse(false);
    }

    /**
     * Creates and submits a batch embedding job.
     *
     * @param context The batch context containing chunks to embed
     * @return The created batch job entity
     */
    @Transactional
    public GeminiBatchJob submitBatchJob(BatchEmbeddingContext context) {
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    GEMINI BATCH EMBEDDING STARTED                        ║");
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
        log.info("→ Ingestion Job: {}", context.ingestionJobId());
        log.info("→ Document: {}", context.docId());
        log.info("→ Chunks: {}", context.chunks().size());

        // Get model configuration
        AiModelConfig modelConfig = modelConfigRepo.findById(context.modelConfigId())
                .orElseThrow(() -> new IllegalArgumentException("Model config not found: " + context.modelConfigId()));

        if (modelConfig.getApiKey() == null || modelConfig.getApiKey().isBlank()) {
            throw new IllegalStateException("Gemini API key not configured for model: " + modelConfig.getName());
        }

        // Create batch job record
        GeminiBatchJob batchJob = GeminiBatchJob.builder()
                .ingestionJobId(context.ingestionJobId())
                .docId(context.docId())
                .status(GeminiBatchJobStatus.PENDING)
                .totalRequests(context.chunks().size())
                .embeddingModel(modelConfig.getName())
                .embeddingDimension(modelConfig.getDimension())
                .modelConfigId(context.modelConfigId())
                .createdBy(currentUser())
                .build();

        // Build the batch request payload
        String requestPayload = buildBatchRequestPayload(context.chunks(), modelConfig);
        batchJob.setRequestPayload(requestPayload);

        batchJob = batchJobRepo.save(batchJob);
        
        // Store context for result processing
        pendingContexts.put(batchJob.getId(), context);

        // Submit to Google Batch API
        try {
            submitToGoogleBatchApi(batchJob, modelConfig);
        } catch (Exception e) {
            log.error("Failed to submit batch job to Google: {}", e.getMessage(), e);
            batchJob.setStatus(GeminiBatchJobStatus.FAILED);
            batchJob.setStatusMessage("Submission failed: " + e.getMessage());
            batchJob.setCompletedAt(LocalDateTime.now());
            batchJobRepo.save(batchJob);
            publishProgress(batchJob);
            throw new RuntimeException("Failed to submit batch embedding job", e);
        }

        publishProgress(batchJob);
        return batchJob;
    }

    /**
     * Submits a pre-built batch job to Google's Batch API.
     * 
     * <p>Used by the corpus-wide batch path where the job entity (with requestPayload and
     * chunkMappingJson) is already constructed by the caller. This overload persists the job
     * and submits to Google without rebuilding context (context is durable on the job row).
     *
     * @param batchJob Pre-built job entity with requestPayload and chunkMappingJson set
     * @param modelConfig The embedding model configuration (for API key)
     * @return The saved and submitted batch job
     */
    @Transactional
    public GeminiBatchJob submitBatchJob(GeminiBatchJob batchJob, AiModelConfig modelConfig) {
        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║        GEMINI BATCH EMBEDDING (Corpus-Wide) STARTED                     ║");
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
        log.info("→ Ingestion Job: {}", batchJob.getIngestionJobId());
        log.info("→ Total Chunks: {}", batchJob.getTotalRequests());
        log.info("→ Model: {} ({}d)", modelConfig.getName(), modelConfig.getDimension());

        if (modelConfig.getApiKey() == null || modelConfig.getApiKey().isBlank()) {
            throw new IllegalStateException("Gemini API key not configured for model: " + modelConfig.getName());
        }

        // Save the pre-built job
        batchJob = batchJobRepo.save(batchJob);

        // Submit to Google Batch API
        try {
            submitToGoogleBatchApi(batchJob, modelConfig);
        } catch (Exception e) {
            log.error("Failed to submit batch job to Google: {}", e.getMessage(), e);
            batchJob.setStatus(GeminiBatchJobStatus.FAILED);
            batchJob.setStatusMessage("Submission failed: " + e.getMessage());
            batchJob.setCompletedAt(LocalDateTime.now());
            batchJobRepo.save(batchJob);
            publishProgress(batchJob);
            throw new RuntimeException("Failed to submit corpus-wide batch embedding job", e);
        }

        publishProgress(batchJob);
        return batchJob;
    }

    /**
     * Gets the current status of a batch job.
     */
    @Transactional(readOnly = true)
    public Optional<GeminiBatchJob> getBatchJob(UUID jobId) {
        return batchJobRepo.findById(jobId);
    }

    /**
     * Gets all batch jobs for an ingestion job.
     */
    @Transactional(readOnly = true)
    public List<GeminiBatchJob> getBatchJobsForIngestion(String ingestionJobId) {
        return batchJobRepo.findByIngestionJobIdOrderByCreatedAtAsc(ingestionJobId);
    }

    /**
     * Cancels a batch job if it's still in progress.
     */
    @Transactional
    public GeminiBatchJob cancelBatchJob(UUID jobId) {
        GeminiBatchJob job = batchJobRepo.findById(jobId)
                .orElseThrow(() -> new NoSuchElementException("Batch job not found: " + jobId));

        if (job.isTerminal()) {
            log.warn("Cannot cancel batch job {} - already in terminal state: {}", jobId, job.getStatus());
            return job;
        }

        // Cancel with Google if we have a batch name
        if (job.getGoogleBatchName() != null) {
            try {
                cancelGoogleBatchJob(job);
            } catch (Exception e) {
                log.warn("Failed to cancel job with Google (may already be completed): {}", e.getMessage());
            }
        }

        job.setStatus(GeminiBatchJobStatus.CANCELLED);
        job.setStatusMessage("Cancelled by user");
        job.setCompletedAt(LocalDateTime.now());
        job = batchJobRepo.save(job);

        pendingContexts.remove(jobId);
        publishProgress(job);
        
        log.info("Cancelled batch job: {}", jobId);
        return job;
    }

    /**
     * Gets the embedding results for a completed batch job.
     * Returns empty if the job hasn't completed yet.
     */
    public List<BatchEmbeddingResult> getResults(UUID jobId) {
        GeminiBatchJob job = batchJobRepo.findById(jobId)
                .orElseThrow(() -> new NoSuchElementException("Batch job not found: " + jobId));

        if (job.getStatus() != GeminiBatchJobStatus.SUCCEEDED) {
            return Collections.emptyList();
        }

        BatchEmbeddingContext context = pendingContexts.get(jobId);
        if (context == null) {
            log.warn("No context found for completed job: {}", jobId);
            return Collections.emptyList();
        }

        // Results should have been processed and stored - retrieve from cache or re-fetch
        return retrieveAndParseResults(job, context);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCHEDULED POLLING
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Polls Google for updates on pending batch jobs.
     * Runs every 30 seconds.
     */
    @Scheduled(fixedDelay = 30000, initialDelay = 60000)
    @Transactional
    public void pollPendingJobs() {
        LocalDateTime cutoff = LocalDateTime.now().minusSeconds(POLL_INTERVAL_SECONDS);
        List<GeminiBatchJob> jobsToPoll = batchJobRepo.findJobsNeedingPoll(cutoff);

        if (jobsToPoll.isEmpty()) {
            return;
        }

        log.debug("Polling {} pending batch job(s)", jobsToPoll.size());

        for (GeminiBatchJob job : jobsToPoll) {
            try {
                pollJobStatus(job);
            } catch (Exception e) {
                log.error("Error polling batch job {}: {}", job.getId(), e.getMessage());
                job.setLastPolledAt(LocalDateTime.now());
                job.setPollCount(job.getPollCount() + 1);
                
                // Mark as failed after too many poll failures
                if (job.getPollCount() > MAX_POLL_COUNT) {
                    job.setStatus(GeminiBatchJobStatus.FAILED);
                    job.setStatusMessage("Exceeded maximum poll attempts");
                    job.setCompletedAt(LocalDateTime.now());
                }
                batchJobRepo.save(job);
            }
        }
    }

    /**
     * Cleans up old completed batch jobs (older than 7 days).
     * Runs daily at 3 AM.
     */
    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void cleanupOldJobs() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(7);
        List<GeminiBatchJob> oldJobs = batchJobRepo.findCompletedJobsBefore(cutoff);
        
        if (!oldJobs.isEmpty()) {
            log.info("Cleaning up {} old batch job(s)", oldJobs.size());
            for (GeminiBatchJob job : oldJobs) {
                pendingContexts.remove(job.getId());
            }
            batchJobRepo.deleteAll(oldJobs);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // INTERNAL METHODS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Builds the JSON payload for a batch embedding request.
     */
    private String buildBatchRequestPayload(List<ChunkToEmbed> chunks, AiModelConfig config) {
        try {
            ArrayNode requests = objectMapper.createArrayNode();

            for (ChunkToEmbed chunk : chunks) {
                ObjectNode request = objectMapper.createObjectNode();
                request.put("key", chunk.key());

                ObjectNode requestBody = objectMapper.createObjectNode();
                ObjectNode content = objectMapper.createObjectNode();
                ArrayNode parts = objectMapper.createArrayNode();
                
                ObjectNode textPart = objectMapper.createObjectNode();
                textPart.put("text", chunk.content());
                parts.add(textPart);
                
                content.set("parts", parts);
                requestBody.set("content", content);

                // Add output dimensionality if specified
                if (config.getDimension() != null && config.getDimension() != 3072) {
                    requestBody.put("output_dimensionality", config.getDimension());
                }

                request.set("request", requestBody);
                requests.add(request);
            }

            return objectMapper.writeValueAsString(requests);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to build batch request payload", e);
        }
    }

    /**
     * Submits the batch job to Google's batchEmbedContents endpoint.
     * NOTE: batchEmbedContents is SYNCHRONOUS - it returns embeddings immediately.
     * Google limits to 100 requests per call, so we chunk and make multiple calls.
     */
    private void submitToGoogleBatchApi(GeminiBatchJob job, AiModelConfig config) {
        String modelName = config.getName();
        String url = String.format("%s/models/%s:batchEmbedContents", GEMINI_API_BASE, modelName);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-goog-api-key", config.getApiKey());

        try {
            // Parse the stored payload (array of {key, request} objects)
            JsonNode storedPayload = objectMapper.readTree(job.getRequestPayload());
            List<JsonNode> allItems = new ArrayList<>();
            storedPayload.forEach(allItems::add);
            
            // Google limits batchEmbedContents to 100 requests per call
            final int BATCH_SIZE = 100;
            int totalItems = allItems.size();
            int numBatches = (int) Math.ceil((double) totalItems / BATCH_SIZE);
            
            log.info("Processing {} chunks in {} batches of up to {}", totalItems, numBatches, BATCH_SIZE);
            
            // Collect all embeddings across batches
            ArrayNode allEmbeddings = objectMapper.createArrayNode();
            
            for (int batchNum = 0; batchNum < numBatches; batchNum++) {
                int start = batchNum * BATCH_SIZE;
                int end = Math.min(start + BATCH_SIZE, totalItems);
                List<JsonNode> batchItems = allItems.subList(start, end);
                
                log.info("→ Batch {}/{}: processing items {} to {}", batchNum + 1, numBatches, start, end - 1);
                
                // Build request for this batch
                ObjectNode body = objectMapper.createObjectNode();
                ArrayNode requestsArray = objectMapper.createArrayNode();
                
                for (JsonNode item : batchItems) {
                    ObjectNode embedRequest = objectMapper.createObjectNode();
                    embedRequest.put("model", "models/" + modelName);
                    
                    JsonNode requestBody = item.path("request");
                    if (requestBody.has("content")) {
                        embedRequest.set("content", requestBody.get("content"));
                    }
                    
                    if (config.getDimension() != null && config.getDimension() != 3072) {
                        embedRequest.put("outputDimensionality", config.getDimension());
                    }
                    
                    requestsArray.add(embedRequest);
                }
                
                body.set("requests", requestsArray);
                
                String requestJson = objectMapper.writeValueAsString(body);
                HttpEntity<String> entity = new HttpEntity<>(requestJson, headers);
                
                ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
                
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    JsonNode responseJson = objectMapper.readTree(response.getBody());
                    JsonNode batchEmbeddings = responseJson.path("embeddings");
                    
                    // Add this batch's embeddings to our collection
                    for (JsonNode emb : batchEmbeddings) {
                        allEmbeddings.add(emb);
                    }
                    
                    log.info("→ Batch {}/{}: received {} embeddings", batchNum + 1, numBatches, batchEmbeddings.size());
                } else {
                    throw new RuntimeException("Unexpected response from batchEmbedContents batch " + (batchNum + 1) + ": " + response.getStatusCode());
                }
                
                // Small delay between batches to avoid rate limiting
                if (batchNum < numBatches - 1) {
                    try { Thread.sleep(100); } catch (InterruptedException ignored) {}
                }
            }
            
            // All batches complete - update job status
            job.setStatus(GeminiBatchJobStatus.SUCCEEDED);
            job.setSubmittedAt(LocalDateTime.now());
            job.setCompletedAt(LocalDateTime.now());
            job.setStatusMessage(String.format("Received %d embeddings in %d batches", allEmbeddings.size(), numBatches));
            batchJobRepo.save(job);
            
            log.info("All batches complete, processing {} total embeddings", allEmbeddings.size());
            
            // Build combined response and process
            ObjectNode combinedResponse = objectMapper.createObjectNode();
            combinedResponse.set("embeddings", allEmbeddings);
            processBatchEmbeddingsResponse(job, config, combinedResponse);
            
        } catch (RestClientException e) {
            throw new RuntimeException("HTTP error calling batchEmbedContents: " + e.getMessage(), e);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("JSON error processing request/response: " + e.getMessage(), e);
        }
    }
    
    /**
     * Processes the synchronous response from batchEmbedContents and persists vectors.
     * Adapted from the async processBatchResults method.
     */
    private void processBatchEmbeddingsResponse(GeminiBatchJob job, AiModelConfig config, JsonNode responseJson) {
        log.info("→ Processing synchronous batch embeddings for job: {}", job.getId());
        
        try {
            // ═══════════════════════════════════════════════════════════════════════
            // STEP 1: Determine the target vector table from the active profile
            // ═══════════════════════════════════════════════════════════════════════
            var activeProfile = profileRepo.findFirstByActiveTrue().orElse(null);
            String vectorTable = (activeProfile != null && activeProfile.getVectorTable() != null)
                    ? activeProfile.getVectorTable()
                    : "vector_store";
            
            log.info("→ Target vector table: {}", vectorTable);

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 2: Parse the durable chunk mapping from the job
            // ═══════════════════════════════════════════════════════════════════════
            Map<String, ChunkMapping> chunkMappings = new HashMap<>();
            if (job.getChunkMappingJson() != null) {
                JsonNode mappingNode = objectMapper.readTree(job.getChunkMappingJson());
                var fields = mappingNode.fields();
                while (fields.hasNext()) {
                    var entry = fields.next();
                    String key = entry.getKey();
                    JsonNode val = entry.getValue();
                    chunkMappings.put(key, new ChunkMapping(
                            val.path("docId").asText(),
                            val.path("vectorId").asText(),
                            val.path("section").asText(),
                            val.path("contentHash").asText(),
                            val.path("docType").asText(),
                            val.path("content").asText()
                    ));
                }
            }
            log.info("→ Loaded {} chunk mappings from durable context", chunkMappings.size());

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 3: Extract embeddings from the synchronous response
            // ═══════════════════════════════════════════════════════════════════════
            JsonNode embeddingsArray = responseJson.path("embeddings");
            JsonNode storedPayload = objectMapper.readTree(job.getRequestPayload());
            
            Map<String, float[]> embeddingsByKey = new HashMap<>();
            for (int i = 0; i < embeddingsArray.size() && i < storedPayload.size(); i++) {
                String key = storedPayload.get(i).path("key").asText();
                JsonNode valuesNode = embeddingsArray.get(i).path("values");
                
                if (valuesNode.isArray() && valuesNode.size() > 0) {
                    float[] embedding = new float[valuesNode.size()];
                    for (int j = 0; j < valuesNode.size(); j++) {
                        embedding[j] = (float) valuesNode.get(j).asDouble();
                    }
                    embeddingsByKey.put(key, embedding);
                }
            }
            log.info("→ Extracted {} embeddings from response", embeddingsByKey.size());

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 4: Insert vectors into pgvector via JDBC batch
            // ═══════════════════════════════════════════════════════════════════════
            String insertSql = String.format(
                    "INSERT INTO %s (id, content, metadata, embedding) VALUES (?::uuid, ?, ?::json, ?::vector)",
                    sanitizeTableName(vectorTable));

            List<co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry> registryRows = new ArrayList<>();
            LocalDateTime now = LocalDateTime.now();
            int inserted = 0;

            for (var entry : embeddingsByKey.entrySet()) {
                String key = entry.getKey();
                float[] embedding = entry.getValue();
                ChunkMapping mapping = chunkMappings.get(key);
                
                if (mapping == null) {
                    log.warn("No mapping found for key: {}", key);
                    continue;
                }

                try {
                    // Build metadata JSON
                    Map<String, Object> metadata = new HashMap<>();
                    metadata.put("doc_id", mapping.docId());
                    metadata.put("section", mapping.section());
                    metadata.put("source", "client");
                    metadata.put("doc_type", mapping.docType());
                    String metadataJson = objectMapper.writeValueAsString(metadata);

                    // Insert into vector table
                    jdbcTemplate.update(insertSql,
                            mapping.vectorId(),
                            mapping.content(),  // store the chunk text — RAG feeds this to the LLM as context
                            metadataJson,
                            embeddingToString(embedding));

                    // Build registry row
                    registryRows.add(co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry.builder()
                            .docId(mapping.docId())
                            .section(mapping.section())
                            .contentHash(mapping.contentHash())
                            .vectorId(UUID.fromString(mapping.vectorId()))
                            .lastIngested(now)
                            .embeddingModel(job.getEmbeddingModel())
                            .embeddingDim(job.getEmbeddingDimension())
                            .active(true)
                            .build());

                    inserted++;
                } catch (Exception e) {
                    log.warn("Failed to insert vector for key {}: {}", key, e.getMessage());
                }
            }

            // ═══════════════════════════════════════════════════════════════════════
            // STEP 5: Save chunk registry entries
            // ═══════════════════════════════════════════════════════════════════════
            if (!registryRows.isEmpty()) {
                for (var row : registryRows) {
                    chunkRegistry.findByDocIdAndSection(row.getDocId(), row.getSection())
                            .ifPresentOrElse(
                                    existing -> {
                                        existing.setVectorId(row.getVectorId());
                                        existing.setLastIngested(row.getLastIngested());
                                        existing.setEmbeddingModel(row.getEmbeddingModel());
                                        existing.setEmbeddingDim(row.getEmbeddingDim());
                                        existing.setActive(true);
                                        chunkRegistry.save(existing);
                                    },
                                    () -> chunkRegistry.save(row)
                            );
                }
            }

            log.info("→ Inserted {} vectors into {}, saved {} registry entries", 
                    inserted, vectorTable, registryRows.size());
            
            job.setTotalRequests(embeddingsByKey.size());
            job.setStatusMessage(String.format("Processed %d embeddings successfully", inserted));
            batchJobRepo.save(job);
            
        } catch (Exception e) {
            log.error("Failed to process batch embeddings response", e);
            job.setStatus(GeminiBatchJobStatus.FAILED);
            job.setStatusMessage("Failed to process embeddings: " + e.getMessage());
            batchJobRepo.save(job);
            throw new RuntimeException("Failed to process batch embeddings", e);
        }
    }

    /**
     * Polls Google for the status of a batch job.
     */
    private void pollJobStatus(GeminiBatchJob job) {
        if (job.getGoogleBatchName() == null) {
            log.warn("Cannot poll job {} - no Google batch name", job.getId());
            return;
        }

        GeminiBatchJobStatus previousStatus = job.getStatus();

        AiModelConfig config = modelConfigRepo.findById(job.getModelConfigId())
                .orElseThrow(() -> new IllegalStateException("Model config not found"));

        String url = String.format("%s/%s", GEMINI_API_BASE, job.getGoogleBatchName());

        HttpHeaders headers = new HttpHeaders();
        headers.set("x-goog-api-key", config.getApiKey());

        try {
            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode responseJson = objectMapper.readTree(response.getBody());
                updateJobFromResponse(job, responseJson, config);
            }
        } catch (RestClientException e) {
            log.error("Error polling batch job {}: {}", job.getId(), e.getMessage());
        } catch (JsonProcessingException e) {
            log.error("Error parsing poll response for job {}: {}", job.getId(), e.getMessage());
        }

        job.setLastPolledAt(LocalDateTime.now());
        job.setPollCount(job.getPollCount() + 1);
        batchJobRepo.save(job);
        publishProgress(job);

        // If just transitioned to SUCCEEDED, process and persist embeddings
        if (previousStatus != GeminiBatchJobStatus.SUCCEEDED && 
            job.getStatus() == GeminiBatchJobStatus.SUCCEEDED) {
            log.info("╔══════════════════════════════════════════════════════════════════════════╗");
            log.info("║         BATCH JOB SUCCEEDED - Processing results                        ║");
            log.info("╚══════════════════════════════════════════════════════════════════════════╝");
            try {
                processBatchResults(job, config);
            } catch (Exception e) {
                log.error("Failed to process batch results for job {}: {}", job.getId(), e.getMessage(), e);
                job.setStatusMessage("Embedding succeeded but vector persistence failed: " + e.getMessage());
                batchJobRepo.save(job);
            }
        }
    }

    /**
     * Updates the job entity from Google's response.
     */
    private void updateJobFromResponse(GeminiBatchJob job, JsonNode response, AiModelConfig config) {
        String state = response.path("metadata").path("state").asText(
                response.path("state").asText("UNKNOWN"));

        GeminiBatchJobStatus newStatus = mapGoogleStateToStatus(state);
        job.setStatus(newStatus);

        // Check for completion
        if (response.has("done") && response.get("done").asBoolean()) {
            job.setCompletedAt(LocalDateTime.now());
            
            // Get result file if available
            if (response.has("response")) {
                JsonNode respNode = response.get("response");
                if (respNode.has("responsesFile")) {
                    job.setResultFileName(respNode.get("responsesFile").asText());
                }
            }

            // Get statistics if available
            JsonNode metadata = response.path("metadata");
            if (metadata.has("batchStats")) {
                JsonNode stats = metadata.get("batchStats");
                job.setSucceededRequests(stats.path("successfulRequestCount").asInt(0));
                job.setFailedRequests(stats.path("failedRequestCount").asInt(0));
            }
        }

        // Check for errors
        if (response.has("error")) {
            JsonNode error = response.get("error");
            job.setStatusMessage(error.path("message").asText("Unknown error"));
            job.setStatus(GeminiBatchJobStatus.FAILED);
            job.setCompletedAt(LocalDateTime.now());
        }

        log.debug("Updated batch job {} status: {}", job.getId(), job.getStatus());
    }

    /**
     * Maps Google's JOB_STATE_* to our enum.
     */
    private GeminiBatchJobStatus mapGoogleStateToStatus(String googleState) {
        return switch (googleState) {
            case "JOB_STATE_PENDING" -> GeminiBatchJobStatus.SUBMITTED;
            case "JOB_STATE_RUNNING" -> GeminiBatchJobStatus.RUNNING;
            case "JOB_STATE_SUCCEEDED" -> GeminiBatchJobStatus.SUCCEEDED;
            case "JOB_STATE_FAILED" -> GeminiBatchJobStatus.FAILED;
            case "JOB_STATE_CANCELLED" -> GeminiBatchJobStatus.CANCELLED;
            case "JOB_STATE_EXPIRED" -> GeminiBatchJobStatus.EXPIRED;
            default -> GeminiBatchJobStatus.SUBMITTED;
        };
    }

    /**
     * Cancels a batch job with Google.
     */
    private void cancelGoogleBatchJob(GeminiBatchJob job) {
        AiModelConfig config = modelConfigRepo.findById(job.getModelConfigId())
                .orElseThrow(() -> new IllegalStateException("Model config not found"));

        String url = String.format("%s/%s:cancel", GEMINI_API_BASE, job.getGoogleBatchName());

        HttpHeaders headers = new HttpHeaders();
        headers.set("x-goog-api-key", config.getApiKey());

        HttpEntity<Void> entity = new HttpEntity<>(headers);
        restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
    }

    /**
     * Retrieves and parses results from a completed batch job.
     */
    private List<BatchEmbeddingResult> retrieveAndParseResults(GeminiBatchJob job, BatchEmbeddingContext context) {
        List<BatchEmbeddingResult> results = new ArrayList<>();

        // Check for inline responses first
        AiModelConfig config = modelConfigRepo.findById(job.getModelConfigId())
                .orElseThrow(() -> new IllegalStateException("Model config not found"));

        String url = String.format("%s/%s", GEMINI_API_BASE, job.getGoogleBatchName());

        HttpHeaders headers = new HttpHeaders();
        headers.set("x-goog-api-key", config.getApiKey());

        try {
            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode responseJson = objectMapper.readTree(response.getBody());
                
                // Check for inline responses
                JsonNode inlinedResponses = responseJson.path("dest").path("inlinedEmbedContentResponses");
                if (!inlinedResponses.isMissingNode() && inlinedResponses.isArray()) {
                    results = parseInlineResponses(inlinedResponses, context);
                } 
                // Check for file-based responses
                else if (job.getResultFileName() != null) {
                    results = downloadAndParseFileResults(job, config, context);
                }
            }
        } catch (Exception e) {
            log.error("Error retrieving batch results for job {}: {}", job.getId(), e.getMessage());
        }

        return results;
    }

    /**
     * Parses inline embedding responses.
     */
    private List<BatchEmbeddingResult> parseInlineResponses(JsonNode responses, BatchEmbeddingContext context) {
        List<BatchEmbeddingResult> results = new ArrayList<>();
        Map<String, ChunkToEmbed> chunksByKey = new HashMap<>();
        for (ChunkToEmbed chunk : context.chunks()) {
            chunksByKey.put(chunk.key(), chunk);
        }

        for (int i = 0; i < responses.size(); i++) {
            JsonNode item = responses.get(i);
            String key = item.path("key").asText("request-" + i);
            ChunkToEmbed chunk = chunksByKey.get(key);

            if (item.has("response")) {
                JsonNode embeddingNode = item.path("response").path("embedding").path("values");
                if (embeddingNode.isArray()) {
                    float[] embedding = new float[embeddingNode.size()];
                    for (int j = 0; j < embeddingNode.size(); j++) {
                        embedding[j] = (float) embeddingNode.get(j).asDouble();
                    }
                    results.add(new BatchEmbeddingResult(
                            key,
                            chunk != null ? chunk.vectorId() : null,
                            embedding,
                            null
                    ));
                }
            } else if (item.has("error")) {
                results.add(new BatchEmbeddingResult(
                        key,
                        chunk != null ? chunk.vectorId() : null,
                        null,
                        item.path("error").path("message").asText("Unknown error")
                ));
            }
        }

        return results;
    }

    /**
     * Downloads and parses file-based results.
     */
    private List<BatchEmbeddingResult> downloadAndParseFileResults(GeminiBatchJob job, AiModelConfig config, BatchEmbeddingContext context) {
        List<BatchEmbeddingResult> results = new ArrayList<>();

        String downloadUrl = String.format("%s/%s:download?alt=media", GEMINI_API_BASE, job.getResultFileName());

        HttpHeaders headers = new HttpHeaders();
        headers.set("x-goog-api-key", config.getApiKey());

        try {
            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(downloadUrl, HttpMethod.GET, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                // JSONL format - each line is a separate JSON object
                String[] lines = response.getBody().split("\n");
                Map<String, ChunkToEmbed> chunksByKey = new HashMap<>();
                for (ChunkToEmbed chunk : context.chunks()) {
                    chunksByKey.put(chunk.key(), chunk);
                }

                for (String line : lines) {
                    if (line.isBlank()) continue;
                    
                    JsonNode item = objectMapper.readTree(line);
                    String key = item.path("key").asText();
                    ChunkToEmbed chunk = chunksByKey.get(key);

                    if (item.has("response")) {
                        JsonNode embeddingNode = item.path("response").path("embedding").path("values");
                        if (embeddingNode.isArray()) {
                            float[] embedding = new float[embeddingNode.size()];
                            for (int j = 0; j < embeddingNode.size(); j++) {
                                embedding[j] = (float) embeddingNode.get(j).asDouble();
                            }
                            results.add(new BatchEmbeddingResult(
                                    key,
                                    chunk != null ? chunk.vectorId() : null,
                                    embedding,
                                    null
                            ));
                        }
                    } else if (item.has("error")) {
                        results.add(new BatchEmbeddingResult(
                                key,
                                chunk != null ? chunk.vectorId() : null,
                                null,
                                item.path("error").path("message").asText("Unknown error")
                        ));
                    }
                }
            }
        } catch (Exception e) {
            log.error("Error downloading batch results from file {}: {}", job.getResultFileName(), e.getMessage());
        }

        return results;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // VECTOR PERSISTENCE (called when batch job reaches SUCCEEDED)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Processes batch results and persists vectors to the active profile's table.
     * 
     * <p>This is called when the poller detects a SUCCEEDED transition. It:
     * <ol>
     *   <li>Fetches embedding results from Google (inline or file)</li>
     *   <li>Reads chunk mapping from the job's durable {@code chunkMappingJson}</li>
     *   <li>Inserts vectors into the active profile's vector table via JDBC</li>
     *   <li>Creates/updates chunk registry entries</li>
     * </ol>
     */
    private void processBatchResults(GeminiBatchJob job, AiModelConfig config) {
        log.info("→ Processing batch results for job: {}", job.getId());

        // ═══════════════════════════════════════════════════════════════════════
        // STEP 1: Determine the target vector table from the active profile
        // ═══════════════════════════════════════════════════════════════════════
        var activeProfile = profileRepo.findFirstByActiveTrue().orElse(null);
        String vectorTable = (activeProfile != null && activeProfile.getVectorTable() != null)
                ? activeProfile.getVectorTable()
                : "vector_store";
        
        log.info("→ Target vector table: {}", vectorTable);

        // ═══════════════════════════════════════════════════════════════════════
        // STEP 2: Parse the durable chunk mapping from the job
        // ═══════════════════════════════════════════════════════════════════════
        Map<String, ChunkMapping> chunkMappings = new HashMap<>();
        try {
            if (job.getChunkMappingJson() != null) {
                JsonNode mappingNode = objectMapper.readTree(job.getChunkMappingJson());
                var fields = mappingNode.fields();
                while (fields.hasNext()) {
                    var entry = fields.next();
                    String key = entry.getKey();
                    JsonNode val = entry.getValue();
                    chunkMappings.put(key, new ChunkMapping(
                            val.path("docId").asText(),
                            val.path("vectorId").asText(),
                            val.path("section").asText(),
                            val.path("contentHash").asText(),
                            val.path("docType").asText(),
                            val.path("content").asText()
                    ));
                }
            }
        } catch (Exception e) {
            log.error("Failed to parse chunk mapping JSON: {}", e.getMessage());
            throw new RuntimeException("Failed to parse chunk mapping", e);
        }
        
        log.info("→ Loaded {} chunk mappings from durable context", chunkMappings.size());

        // ═══════════════════════════════════════════════════════════════════════
        // STEP 3: Fetch embeddings from Google
        // ═══════════════════════════════════════════════════════════════════════
        Map<String, float[]> embeddingsByKey = fetchEmbeddingsFromGoogle(job, config);
        log.info("→ Fetched {} embeddings from Google", embeddingsByKey.size());

        // ═══════════════════════════════════════════════════════════════════════
        // STEP 4: Insert vectors into pgvector via JDBC batch
        // ═══════════════════════════════════════════════════════════════════════
        String insertSql = String.format(
                "INSERT INTO %s (id, content, metadata, embedding) VALUES (?::uuid, ?, ?::json, ?::vector)",
                sanitizeTableName(vectorTable));

        List<co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry> registryRows = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        int inserted = 0;

        for (var entry : embeddingsByKey.entrySet()) {
            String key = entry.getKey();
            float[] embedding = entry.getValue();
            ChunkMapping mapping = chunkMappings.get(key);
            
            if (mapping == null) {
                log.warn("No mapping found for key: {}", key);
                continue;
            }

            try {
                // Build metadata JSON
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("doc_id", mapping.docId());
                metadata.put("section", mapping.section());
                metadata.put("source", "client");
                metadata.put("doc_type", mapping.docType());
                String metadataJson = objectMapper.writeValueAsString(metadata);

                // Insert into vector table
                jdbcTemplate.update(insertSql,
                        mapping.vectorId(),
                        mapping.content(),  // store the chunk text — RAG feeds this to the LLM as context
                        metadataJson,
                        embeddingToString(embedding));

                // Build registry row
                registryRows.add(co.ke.emtechhousee.emtr.ai.knowledgebase.entity.KbChunkRegistry.builder()
                        .docId(mapping.docId())
                        .section(mapping.section())
                        .contentHash(mapping.contentHash())
                        .vectorId(UUID.fromString(mapping.vectorId()))
                        .lastIngested(now)
                        .embeddingModel(job.getEmbeddingModel())
                        .embeddingDim(job.getEmbeddingDimension())
                        .active(true)
                        .build());

                inserted++;
            } catch (Exception e) {
                log.error("Failed to insert vector for key {}: {}", key, e.getMessage());
            }
        }

        // ═══════════════════════════════════════════════════════════════════════
        // STEP 5: Batch save chunk registry entries
        // ═══════════════════════════════════════════════════════════════════════
        if (!registryRows.isEmpty()) {
            chunkRegistry.saveAll(registryRows);
            log.info("→ Saved {} chunk registry entries", registryRows.size());
        }

        job.setStatusMessage("Processed: " + inserted + " vectors persisted");
        batchJobRepo.save(job);

        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║         BATCH RESULTS PROCESSED SUCCESSFULLY                            ║");
        log.info("║         Vectors inserted: {}                                            ", inserted);
        log.info("║         Target table: {}                                                ", vectorTable);
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
    }

    /** Chunk mapping from the durable JSON context. */
    private record ChunkMapping(String docId, String vectorId, String section, String contentHash, String docType, String content) {}

    /**
     * Fetches embeddings from Google's batch result (inline or file-based).
     */
    private Map<String, float[]> fetchEmbeddingsFromGoogle(GeminiBatchJob job, AiModelConfig config) {
        Map<String, float[]> results = new HashMap<>();

        String url = String.format("%s/%s", GEMINI_API_BASE, job.getGoogleBatchName());
        HttpHeaders headers = new HttpHeaders();
        headers.set("x-goog-api-key", config.getApiKey());

        try {
            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode responseJson = objectMapper.readTree(response.getBody());

                // Try inline responses first
                JsonNode inlined = responseJson.path("response").path("embeddings");
                if (!inlined.isMissingNode() && inlined.isArray()) {
                    results = parseEmbeddingsArray(inlined);
                }
                // Or try inlinedEmbedContentResponses
                JsonNode inlinedResponses = responseJson.path("dest").path("inlinedEmbedContentResponses");
                if (results.isEmpty() && !inlinedResponses.isMissingNode() && inlinedResponses.isArray()) {
                    results = parseInlinedEmbedContentResponses(inlinedResponses);
                }
                // Fall back to file download
                if (results.isEmpty() && job.getResultFileName() != null) {
                    results = downloadAndParseEmbeddingsFile(job, config);
                }
            }
        } catch (Exception e) {
            log.error("Error fetching embeddings from Google: {}", e.getMessage(), e);
        }

        return results;
    }

    private Map<String, float[]> parseEmbeddingsArray(JsonNode embeddings) {
        Map<String, float[]> results = new HashMap<>();
        for (int i = 0; i < embeddings.size(); i++) {
            JsonNode item = embeddings.get(i);
            String key = item.path("key").asText("chunk-" + i);
            JsonNode values = item.path("values");
            if (values.isArray()) {
                float[] embedding = new float[values.size()];
                for (int j = 0; j < values.size(); j++) {
                    embedding[j] = (float) values.get(j).asDouble();
                }
                results.put(key, embedding);
            }
        }
        return results;
    }

    private Map<String, float[]> parseInlinedEmbedContentResponses(JsonNode responses) {
        Map<String, float[]> results = new HashMap<>();
        for (int i = 0; i < responses.size(); i++) {
            JsonNode item = responses.get(i);
            String key = item.path("key").asText("chunk-" + i);
            JsonNode values = item.path("response").path("embedding").path("values");
            if (values.isArray()) {
                float[] embedding = new float[values.size()];
                for (int j = 0; j < values.size(); j++) {
                    embedding[j] = (float) values.get(j).asDouble();
                }
                results.put(key, embedding);
            }
        }
        return results;
    }

    private Map<String, float[]> downloadAndParseEmbeddingsFile(GeminiBatchJob job, AiModelConfig config) {
        Map<String, float[]> results = new HashMap<>();
        
        String downloadUrl = String.format("%s/%s:download?alt=media", GEMINI_API_BASE, job.getResultFileName());
        HttpHeaders headers = new HttpHeaders();
        headers.set("x-goog-api-key", config.getApiKey());

        try {
            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(downloadUrl, HttpMethod.GET, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                // JSONL format
                String[] lines = response.getBody().split("\n");
                for (String line : lines) {
                    if (line.isBlank()) continue;
                    JsonNode item = objectMapper.readTree(line);
                    String key = item.path("key").asText();
                    JsonNode values = item.path("response").path("embedding").path("values");
                    if (!key.isEmpty() && values.isArray()) {
                        float[] embedding = new float[values.size()];
                        for (int j = 0; j < values.size(); j++) {
                            embedding[j] = (float) values.get(j).asDouble();
                        }
                        results.put(key, embedding);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Error downloading embeddings file: {}", e.getMessage(), e);
        }

        return results;
    }

    /** Converts a float array to pgvector string format: [0.1,0.2,...] */
    private String embeddingToString(float[] embedding) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < embedding.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(embedding[i]);
        }
        sb.append("]");
        return sb.toString();
    }

    /** Basic SQL injection protection for table names. */
    private String sanitizeTableName(String tableName) {
        if (tableName == null || !tableName.matches("^[a-zA-Z_][a-zA-Z0-9_]*$")) {
            throw new IllegalArgumentException("Invalid table name: " + tableName);
        }
        return tableName;
    }

    /**
     * Publishes job progress to WebSocket subscribers.
     */
    private void publishProgress(GeminiBatchJob job) {
        try {
            Map<String, Object> progress = new HashMap<>();
            progress.put("jobId", job.getId().toString());
            progress.put("googleBatchName", job.getGoogleBatchName());
            progress.put("status", job.getStatus().name());
            progress.put("progressPercent", job.getProgressPercent());
            progress.put("totalRequests", job.getTotalRequests());
            progress.put("succeededRequests", job.getSucceededRequests());
            progress.put("failedRequests", job.getFailedRequests());
            progress.put("statusMessage", job.getStatusMessage());
            progress.put("isTerminal", job.isTerminal());

            // Publish to job-specific topic
            messagingTemplate.convertAndSend(BATCH_TOPIC_PREFIX + job.getId(), progress);

            // Also publish to ingestion job topic if available
            if (job.getIngestionJobId() != null) {
                messagingTemplate.convertAndSend("/topic/ai.ingestion." + job.getIngestionJobId() + ".batch", progress);
            }

            log.trace("Published batch progress: {} ({})", job.getId(), job.getStatus());
        } catch (Exception e) {
            log.warn("Could not publish batch progress: {}", e.getMessage());
        }
    }

    private String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "system";
    }
}
