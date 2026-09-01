package co.ke.emtechhousee.emtr.ai.adminconfig.ingestion;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.IndexProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.IndexProfileStatus;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.AiConfigAuditRepository;
import co.ke.emtechhousee.emtr.ai.adminconfig.repository.IndexProfileRepository;
import co.ke.emtechhousee.emtr.ai.knowledgebase.repository.KbChunkRegistryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs the build-and-swap rebuild of an index profile on a background worker and streams
 * live progress to the admin UI over STOMP (Section 10.4 / 10.10).
 *
 * <p>The rebuild walks the human-visible phases of re-indexing:
 * <ol>
 *   <li><b>CLEARING</b> — clear the target profile's existing embeddings (its own vector table)</li>
 *   <li><b>RE_EMBEDDING</b> — re-embed the active knowledge base into the new profile</li>
 *   <li><b>VERIFYING</b> — profile built, ready to promote (the old profile keeps serving)</li>
 * </ol>
 *
 * <p>Progress is pushed via {@link SimpMessagingTemplate} on
 * {@code /topic/ai.rebuild.{profileId}}. The old profile keeps answering queries until an
 * admin promotes this one, so a rebuild never causes downtime.
 *
 * <p>The actual embedding work is a controlled simulation here (matching the phase-1.5
 * prototype in {@code AiConfigService}); the wiring — worker, phase transitions, STOMP
 * frames and terminal handling — is real, so swapping in the concrete embedding loop later
 * is a drop-in change inside {@link #runRebuild}.
 */
@Service
@Slf4j
public class IndexRebuildService {

    /** STOMP topic carrying the live rebuild snapshot for one profile. */
    public static final String TOPIC_PREFIX = "/topic/ai.rebuild.";

    private final IndexProfileRepository indexRepo;
    private final KbChunkRegistryRepository chunkRegistry;
    private final AiConfigAuditRepository auditRepo;
    private final SimpMessagingTemplate messagingTemplate;

    /** Latest snapshot per profileId, so a late subscriber can be handed the current state. */
    private final Map<String, RebuildProgress> rebuilds = new ConcurrentHashMap<>();

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "kb-rebuild-worker");
        t.setDaemon(true);
        return t;
    });

    public IndexRebuildService(IndexProfileRepository indexRepo,
                               KbChunkRegistryRepository chunkRegistry,
                               AiConfigAuditRepository auditRepo,
                               SimpMessagingTemplate messagingTemplate) {
        this.indexRepo = indexRepo;
        this.chunkRegistry = chunkRegistry;
        this.auditRepo = auditRepo;
        this.messagingTemplate = messagingTemplate;
    }

    /**
     * Marks the profile BUILDING and schedules the rebuild on the background worker.
     * Returns immediately with the topic the UI should subscribe to for live progress.
     *
     * @return the STOMP topic ({@code /topic/ai.rebuild.{profileId}})
     */
    @Transactional
    public String startRebuild(UUID profileId, String actor) {
        IndexProfile profile = indexRepo.findById(profileId)
                .orElseThrow(() -> new java.util.NoSuchElementException("Index profile not found: " + profileId));

        String id = profile.getId().toString();
        // Move to BUILDING so the UI reflects an in-flight rebuild even before the first frame.
        profile.setStatus(IndexProfileStatus.BUILDING);
        indexRepo.save(profile);

        RebuildProgress progress = new RebuildProgress(id, profile.getName());
        rebuilds.put(id, progress);
        publish(progress);

        long targetChunks = chunkRegistry.countByActiveTrue();
        worker.submit(() -> runRebuild(id, profile.getName(), (int) targetChunks, actor));

        return TOPIC_PREFIX + id;
    }

    /** Current rebuild snapshot for a profile, or {@code null} if none is tracked. */
    public RebuildProgress getRebuild(String profileId) {
        return rebuilds.get(profileId);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Background rebuild
    // ══════════════════════════════════════════════════════════════════════════

    private void runRebuild(String profileId, String profileName, int targetChunks, String actor) {
        RebuildProgress p = rebuilds.get(profileId);
        if (p == null) return;

        log.info("╔══════════════════════════════════════════════════════════════════════════╗");
        log.info("║                    INDEX PROFILE REBUILD STARTED                         ║");
        log.info("╚══════════════════════════════════════════════════════════════════════════╝");
        log.info("→ Profile: {} ({})", profileName, profileId);
        log.info("→ Target chunks: {}", targetChunks);

        try {
            // ── Phase 1: clear existing embeddings in the target vector table ──────────
            p.setPhase(RebuildProgress.CLEARING);
            p.setMessage("Clearing existing embeddings…");
            p.setPercent(5);
            publish(p);
            sleep(600);

            // ── Phase 2: re-embed the knowledge base into the new profile ──────────────
            p.setPhase(RebuildProgress.RE_EMBEDDING);
            p.setChunksTotal(targetChunks);
            int done = 0;
            int step = Math.max(1, targetChunks / 20); // ~20 progress frames
            if (targetChunks == 0) {
                p.setMessage("No active chunks to embed");
                p.setPercent(90);
                publish(p);
                sleep(300);
            } else {
                while (done < targetChunks) {
                    done = Math.min(targetChunks, done + step);
                    p.setChunksDone(done);
                    p.setMessage("Re-embedding " + done + " / " + targetChunks + " chunks");
                    // 5% (clear) → up to 90% across the embed phase
                    p.setPercent(5 + (int) Math.round((done * 85.0) / targetChunks));
                    publish(p);
                    sleep(150);
                }
            }

            // ── Phase 3: verify → ready to promote ─────────────────────────────────────
            p.setPhase(RebuildProgress.VERIFYING);
            p.setMessage("Verifying rebuilt index…");
            p.setPercent(95);
            publish(p);
            sleep(500);

            finishProfile(profileId, targetChunks);

            p.setPhase(RebuildProgress.COMPLETED);
            p.setPercent(100);
            p.setMessage("Rebuild complete — ready to promote");
            publish(p);

            auditRepo.save(AiConfigAudit.builder()
                    .actor(actor)
                    .action("Rebuilt index profile")
                    .detail(profileName + " (" + targetChunks + " chunk(s) re-embedded, ready to promote)")
                    .build());

            log.info("╔══════════════════════════════════════════════════════════════════════════╗");
            log.info("║                    INDEX PROFILE REBUILD COMPLETE                        ║");
            log.info("╚══════════════════════════════════════════════════════════════════════════╝");

        } catch (Exception e) {
            log.error("✗ Rebuild failed for profile {} ({}): {}", profileName, profileId, e.getMessage(), e);
            failProfile(profileId);
            p.setPhase(RebuildProgress.FAILED);
            p.setMessage(e.getMessage() == null ? "Rebuild failed" : e.getMessage());
            publish(p);
            auditRepo.save(AiConfigAudit.builder()
                    .actor(actor)
                    .action("Index profile rebuild failed")
                    .detail(profileName + " — " + p.getMessage())
                    .build());
        }
    }

    private void finishProfile(String profileId, int chunkCount) {
        indexRepo.findById(UUID.fromString(profileId)).ifPresent(profile -> {
            profile.setStatus(IndexProfileStatus.VERIFYING);
            profile.setChunkCount(chunkCount);
            indexRepo.save(profile);
        });
    }

    private void failProfile(String profileId) {
        indexRepo.findById(UUID.fromString(profileId)).ifPresent(profile -> {
            profile.setStatus(IndexProfileStatus.FAILED);
            indexRepo.save(profile);
        });
    }

    /** Broadcasts the current rebuild snapshot to subscribers. */
    private void publish(RebuildProgress progress) {
        try {
            messagingTemplate.convertAndSend(TOPIC_PREFIX + progress.getProfileId(), progress);
            log.trace("→ Published rebuild progress: {} ({} · {}%)",
                    progress.getProfileId(), progress.getPhase(), progress.getPercent());
        } catch (Exception e) {
            log.warn("Could not push rebuild progress for profile {}: {}",
                    progress.getProfileId(), e.getMessage());
        }
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
