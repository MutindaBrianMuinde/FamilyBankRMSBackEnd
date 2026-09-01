package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.RagBuilderDtos.*;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ChunkingStrategy;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelType;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RuntimeProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiConfigAuditRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiModelConfigRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.ChunkingStrategyRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RagProfileRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.RuntimeProfileRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Business logic for the RAG Builder (Section 10.x):
 * <ul>
 *   <li>CRUD for named {@link ChunkingStrategy} rows.</li>
 *   <li>CRUD for composable {@link RagProfile} rows, each referencing embedding/LLM/reranker
 *       models from the registry plus a chunking strategy.</li>
 *   <li>Activation of exactly one profile, which promotes its referenced models to registry
 *       defaults and folds its query-time settings into the current {@link RuntimeProfile}.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RagBuilderService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ChunkingStrategyRepository chunkingRepo;
    private final RagProfileRepository profileRepo;
    private final AiModelConfigRepository modelRepo;
    private final RuntimeProfileRepository runtimeRepo;
    private final AiConfigAuditRepository auditRepo;
    private final ModelResolver modelResolver;

    // ══════════════════════════════════════════════════════════════════════════
    // Chunking strategies
    // ══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<ChunkingStrategyDto> listChunkingStrategies() {
        return chunkingRepo.findAllByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    @Transactional
    public ChunkingStrategyDto createChunkingStrategy(ChunkingStrategyRequest req) {
        validateStrategy(req);
        ChunkingStrategy s = ChunkingStrategy.builder()
                .name(req.name().trim())
                .description(req.description())
                .type(req.type())
                .params(req.params())
                .createdBy(currentUser())
                .createdAt(LocalDateTime.now())
                .build();
        ChunkingStrategy saved = chunkingRepo.save(s);
        audit("Created chunking strategy", saved.getName() + " (" + saved.getType() + ")");
        return toDto(saved);
    }

    @Transactional
    public ChunkingStrategyDto updateChunkingStrategy(UUID id, ChunkingStrategyRequest req) {
        validateStrategy(req);
        ChunkingStrategy s = requireStrategy(id);
        s.setName(req.name().trim());
        s.setDescription(req.description());
        s.setType(req.type());
        s.setParams(req.params());
        ChunkingStrategy saved = chunkingRepo.save(s);
        audit("Updated chunking strategy", saved.getName() + " (" + saved.getType() + ")");
        return toDto(saved);
    }

    @Transactional
    public void deleteChunkingStrategy(UUID id) {
        ChunkingStrategy s = requireStrategy(id);
        boolean inUse = profileRepo.findAll().stream()
                .anyMatch(p -> id.equals(p.getChunkingStrategyId()));
        if (inUse) {
            throw new IllegalStateException(
                    "Chunking strategy \"" + s.getName() + "\" is referenced by one or more RAG profiles. "
                            + "Point those profiles at another strategy before deleting it.");
        }
        chunkingRepo.delete(s);
        audit("Deleted chunking strategy", s.getName());
    }

    // ══════════════════════════════════════════════════════════════════════════
    // RAG profiles
    // ══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<RagProfileDto> listProfiles() {
        return profileRepo.findAllByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    @Transactional
    public RagProfileDto createProfile(RagProfileRequest req) {
        validateProfile(req);
        RagProfile p = RagProfile.builder()
                .name(req.name().trim())
                .description(req.description())
                .embeddingModelId(parseId(req.embeddingModelId()))
                .llmModelId(parseId(req.llmModelId()))
                .rerankEnabled(req.rerankEnabled())
                .rerankModelId(req.rerankEnabled() ? parseId(req.rerankModelId()) : null)
                .chunkingStrategyId(parseId(req.chunkingStrategyId()))
                .topK(req.topK() == null ? 8 : req.topK())
                .similarityFloor(req.similarityFloor() == null ? 0.62 : req.similarityFloor())
                .systemPrompt(req.systemPrompt())
                .active(false)
                .createdBy(currentUser())
                .createdAt(LocalDateTime.now())
                .build();
        RagProfile saved = profileRepo.save(p);
        audit("Created RAG profile", saved.getName());
        return toDto(saved);
    }

    @Transactional
    public RagProfileDto updateProfile(UUID id, RagProfileRequest req) {
        validateProfile(req);
        RagProfile p = requireProfile(id);
        p.setName(req.name().trim());
        p.setDescription(req.description());
        p.setEmbeddingModelId(parseId(req.embeddingModelId()));
        p.setLlmModelId(parseId(req.llmModelId()));
        p.setRerankEnabled(req.rerankEnabled());
        p.setRerankModelId(req.rerankEnabled() ? parseId(req.rerankModelId()) : null);
        p.setChunkingStrategyId(parseId(req.chunkingStrategyId()));
        p.setTopK(req.topK() == null ? p.getTopK() : req.topK());
        p.setSimilarityFloor(req.similarityFloor() == null ? p.getSimilarityFloor() : req.similarityFloor());
        p.setSystemPrompt(req.systemPrompt());
        RagProfile saved = profileRepo.save(p);
        audit("Updated RAG profile", saved.getName());
        // If the active profile changed its composition, re-apply so the pipeline stays in sync.
        if (saved.isActive()) {
            applyToPipeline(saved);
        }
        return toDto(saved);
    }

    @Transactional
    public void deleteProfile(UUID id) {
        RagProfile p = requireProfile(id);
        if (p.isActive()) {
            throw new IllegalStateException(
                    "\"" + p.getName() + "\" is the active profile. Activate another profile before deleting it.");
        }
        profileRepo.delete(p);
        audit("Deleted RAG profile", p.getName());
    }

    /**
     * Build/activate a profile: clears the active flag on every other profile, marks this one
     * active, promotes its referenced models to registry defaults, and folds its query-time
     * settings into the current runtime profile so the running pipeline reflects the choice.
     */
    @Transactional
    public RagProfileDto activateProfile(UUID id) {
        RagProfile p = requireProfile(id);

        // Validate references still exist before flipping anything live.
        requireModel(p.getLlmModelId(), ModelType.LLM, "LLM");
        requireModel(p.getEmbeddingModelId(), ModelType.EMBEDDING, "embedding");
        if (p.isRerankEnabled()) {
            requireModel(p.getRerankModelId(), ModelType.RERANKER, "reranker");
        }

        profileRepo.findAll().forEach(other -> {
            if (other.isActive() && !other.getId().equals(id)) {
                other.setActive(false);
                profileRepo.save(other);
            }
        });

        p.setActive(true);
        p.setActivatedAt(LocalDateTime.now());
        RagProfile saved = profileRepo.save(p);

        applyToPipeline(saved);
        modelResolver.invalidateCaches();
        audit("Activated RAG profile", saved.getName() + " is now the running profile");
        return toDto(saved);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Activation side-effects
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Makes the profile's referenced models the registry defaults for their type and folds its
     * query-time settings into the current runtime profile.
     */
    private void applyToPipeline(RagProfile p) {
        setDefaultModel(p.getEmbeddingModelId(), ModelType.EMBEDDING);
        setDefaultModel(p.getLlmModelId(), ModelType.LLM);
        if (p.isRerankEnabled() && p.getRerankModelId() != null) {
            setDefaultModel(p.getRerankModelId(), ModelType.RERANKER);
        }

        runtimeRepo.findFirstByCurrentTrueOrderByVersionDesc().ifPresent(rt -> {
            rt.setTopK(p.getTopK());
            rt.setSimilarityFloor(p.getSimilarityFloor());
            rt.setRerankEnabled(p.isRerankEnabled());

            AiModelConfig llm = p.getLlmModelId() == null ? null : modelRepo.findById(p.getLlmModelId()).orElse(null);
            if (llm != null) {
                rt.setChatProvider(llm.getProvider() == null ? rt.getChatProvider() : llm.getProvider().name());
                rt.setChatModel(llm.getName());
                rt.setChatBaseUrl(llm.getBaseUrl());
                if (llm.getTemperature() != null) rt.setTemperature(llm.getTemperature());
                if (llm.getMaxOutputTokens() != null) rt.setMaxOutputTokens(llm.getMaxOutputTokens());
                if (llm.getContextWindow() != null) rt.setContextWindow(llm.getContextWindow());
                if (llm.getSupportsTools() != null) rt.setSupportsTools(llm.getSupportsTools());
                if (llm.getSupportsJsonSchema() != null) rt.setSupportsJsonSchema(llm.getSupportsJsonSchema());
                if (llm.getSupportsStreaming() != null) rt.setSupportsStreaming(llm.getSupportsStreaming());
            }

            AiModelConfig rerank = (p.isRerankEnabled() && p.getRerankModelId() != null)
                    ? modelRepo.findById(p.getRerankModelId()).orElse(null) : null;
            rt.setRerankModel(rerank == null ? "" : rerank.getName());

            if (p.getSystemPrompt() != null && !p.getSystemPrompt().isBlank()) {
                rt.setSystemPrompt(p.getSystemPrompt());
            }
            rt.setVersion(rt.getVersion() + 1);
            rt.setChangedBy(currentUser());
            rt.setChangedAt(LocalDateTime.now());
            runtimeRepo.save(rt);
        });
    }

    private void setDefaultModel(UUID modelId, ModelType type) {
        if (modelId == null) return;
        modelRepo.findById(modelId).ifPresent(target -> {
            modelRepo.findByModelType(type).forEach(other -> {
                if (other.isDefault() && !other.getId().equals(modelId)) {
                    other.setDefault(false);
                    modelRepo.save(other);
                }
            });
            target.setDefault(true);
            modelRepo.save(target);
        });
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Validation & helpers
    // ══════════════════════════════════════════════════════════════════════════

    private void validateStrategy(ChunkingStrategyRequest req) {
        if (req.name() == null || req.name().isBlank()) {
            throw new IllegalArgumentException("Chunking strategy name is required.");
        }
        if (req.type() == null || req.type().isBlank()) {
            throw new IllegalArgumentException("Chunking strategy type is required.");
        }
    }

    private void validateProfile(RagProfileRequest req) {
        if (req.name() == null || req.name().isBlank()) {
            throw new IllegalArgumentException("RAG profile name is required.");
        }
        if (req.embeddingModelId() == null || req.embeddingModelId().isBlank()) {
            throw new IllegalArgumentException("An embedding model must be selected.");
        }
        if (req.llmModelId() == null || req.llmModelId().isBlank()) {
            throw new IllegalArgumentException("An LLM model must be selected.");
        }
        if (req.chunkingStrategyId() == null || req.chunkingStrategyId().isBlank()) {
            throw new IllegalArgumentException("A chunking strategy must be selected.");
        }
        if (req.rerankEnabled() && (req.rerankModelId() == null || req.rerankModelId().isBlank())) {
            throw new IllegalArgumentException("Re-ranking is enabled but no re-ranker model was selected.");
        }
    }

    private AiModelConfig requireModel(UUID id, ModelType expectedType, String label) {
        if (id == null) {
            throw new IllegalArgumentException("No " + label + " model selected for this profile.");
        }
        AiModelConfig m = modelRepo.findById(id)
                .orElseThrow(() -> new IllegalStateException("The selected " + label + " model no longer exists."));
        if (m.getModelType() != expectedType) {
            throw new IllegalStateException("Selected " + label + " model is not of type " + expectedType + ".");
        }
        return m;
    }

    private ChunkingStrategy requireStrategy(UUID id) {
        return chunkingRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Chunking strategy not found: " + id));
    }

    private RagProfile requireProfile(UUID id) {
        return profileRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("RAG profile not found: " + id));
    }

    private UUID parseId(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid id: " + s);
        }
    }

    private void audit(String action, String detail) {
        auditRepo.save(AiConfigAudit.builder().actor(currentUser()).action(action).detail(detail).build());
    }

    private String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "system";
    }

    private String fmt(LocalDateTime t) {
        return t == null ? "—" : t.format(FMT);
    }

    // ── Mapping ────────────────────────────────────────────────────────────────

    private ChunkingStrategyDto toDto(ChunkingStrategy s) {
        return new ChunkingStrategyDto(
                s.getId().toString(), s.getName(), s.getDescription(), s.getType(), s.getParams(),
                s.getCreatedBy(), fmt(s.getCreatedAt()), fmt(s.getUpdatedAt()));
    }

    private RagProfileDto toDto(RagProfile p) {
        return new RagProfileDto(
                p.getId().toString(),
                p.getName(),
                p.getDescription(),
                idStr(p.getEmbeddingModelId()), modelName(p.getEmbeddingModelId()),
                idStr(p.getLlmModelId()), modelName(p.getLlmModelId()),
                p.isRerankEnabled(),
                idStr(p.getRerankModelId()), modelName(p.getRerankModelId()),
                idStr(p.getChunkingStrategyId()), strategyName(p.getChunkingStrategyId()),
                p.getTopK(),
                p.getSimilarityFloor(),
                p.getSystemPrompt(),
                p.isActive(),
                p.getCreatedBy(), fmt(p.getCreatedAt()), fmt(p.getUpdatedAt()), fmt(p.getActivatedAt()));
    }

    private String idStr(UUID id) {
        return id == null ? null : id.toString();
    }

    private String modelName(UUID id) {
        if (id == null) return null;
        return modelRepo.findById(id).map(AiModelConfig::getName).orElse("(missing)");
    }

    private String strategyName(UUID id) {
        if (id == null) return null;
        return chunkingRepo.findById(id).map(ChunkingStrategy::getName).orElse("(missing)");
    }
}
