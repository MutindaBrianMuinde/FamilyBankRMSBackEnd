package co.ke.emtechhousee.emtr.ai.adminconfig.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A configured model in the registry (Section 10.5 — "registry, not injected bean").
 * One row per model an admin has registered, of a given {@link ModelType}. The default
 * row of each type is the one the pipeline would resolve. Type-specific fields
 * (dimension for embedding, temperature/context for LLM, top-N for reranker) are all
 * carried here and only the relevant ones are shown/edited per type.
 *
 * <h3>Provider Support</h3>
 * <ul>
 *   <li><b>OLLAMA</b> — Local models (no API key needed)</li>
 *   <li><b>GOOGLE</b> — Gemini models (apiKey required)</li>
 *   <li><b>OPENAI</b> — OpenAI models or OpenAI-compatible servers (apiKey + optional baseUrl)</li>
 *   <li><b>ANTHROPIC</b> — Claude models via direct API (apiKey required, chat only)</li>
 *   <li><b>BEDROCK</b> — AWS Bedrock unified API (AWS credentials required)</li>
 *   <li><b>AZURE_OPENAI</b> — Azure-hosted OpenAI (apiKey + endpoint required)</li>
 * </ul>
 */
@Entity
@Table(name = "kb_model_config")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "model_type", nullable = false, length = 20)
    private ModelType modelType;

    /** Provider enum: OLLAMA, GOOGLE, OPENAI, ANTHROPIC, BEDROCK, AZURE_OPENAI.
     *  Uses a resilient converter so legacy/alias values (e.g. "GEMINI") normalize to GOOGLE
     *  on read instead of failing the whole query. */
    @Convert(converter = ModelProviderConverter.class)
    @Column(length = 30)
    private ModelProvider provider;

    /** The model name/identifier, e.g. "gemini-3.5-flash", "bge-m3", "gpt-4o". */
    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "base_url", length = 500)
    private String baseUrl;

    // ── Authentication ─────────────────────────────────────────────────────────
    /** Raw API key for providers that use simple key auth (Google, OpenAI, Anthropic). */
    @Column(name = "api_key", length = 500)
    private String apiKey;

    /** AWS Access Key ID for Bedrock provider. */
    @Column(name = "aws_access_key", length = 200)
    private String awsAccessKey;

    /** AWS Secret Access Key for Bedrock provider. */
    @Column(name = "aws_secret_key", length = 200)
    private String awsSecretKey;

    /** AWS Session Token for temporary credentials (optional). */
    @Column(name = "aws_session_token", length = 500)
    private String awsSessionToken;

    /** AWS Region for Bedrock (e.g., "us-east-1", "eu-west-1"). */
    @Column(name = "aws_region", length = 50)
    private String awsRegion;

    // ── Embedding-specific ─────────────────────────────────────────────────────
    @Column(name = "dimension")
    private Integer dimension;

    @Column(name = "batch_size")
    private Integer batchSize;

    /**
     * Whether to use Google's Batch API for embedding operations (Gemini only).
     * 
     * <p>When enabled for GOOGLE provider embedding models:
     * <ul>
     *   <li>Embeddings are submitted asynchronously to Google's Batch API</li>
     *   <li>50% cost reduction compared to real-time API</li>
     *   <li>Higher throughput (up to 1M rows per batch job)</li>
     *   <li>Turnaround: up to 24 hours (usually much faster)</li>
     * </ul>
     * 
     * <p>Defaults to {@code false} (use standard real-time API).
     * Only applicable when {@code provider == GOOGLE} and {@code modelType == EMBEDDING}.
     */
    @Column(name = "use_batch_api")
    @Builder.Default
    private Boolean useBatchApi = false;

    // ── LLM-specific ───────────────────────────────────────────────────────────
    @Column(name = "temperature")
    private Double temperature;

    @Column(name = "max_output_tokens")
    private Integer maxOutputTokens;

    @Column(name = "context_window")
    private Long contextWindow;

    @Column(name = "supports_tools")
    private Boolean supportsTools;

    @Column(name = "supports_json_schema")
    private Boolean supportsJsonSchema;

    @Column(name = "supports_streaming")
    private Boolean supportsStreaming;

    // ── Reranker-specific ──────────────────────────────────────────────────────
    @Column(name = "top_n")
    private Integer topN;

    // ── Common ─────────────────────────────────────────────────────────────────
    @Column(name = "is_default", nullable = false)
    @Builder.Default
    private boolean isDefault = false;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @Column(name = "created_by", length = 150)
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
