package co.ke.emtechhousee.emtr.ai.rag.conversation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Server-side conversation memory with a write-through in-memory cache (Phase 5/6).
 *
 * <p>Persists conversation turns to the DB (durable across restarts / multi-tab) while serving reads
 * from an in-memory cache so the chat hot-path never pays a DB round-trip to assemble history.
 *
 * <h3>Consistency model</h3>
 * <ul>
 *   <li><b>Write-through:</b> {@link #append} writes to the DB inside a transaction, then updates the
 *       cache. If the DB write fails, the cache is not mutated.</li>
 *   <li><b>Cache-first reads:</b> {@link #load} returns the cached list if present, else loads from
 *       the DB and populates the cache.</li>
 *   <li><b>Per-conversation locking:</b> appends/compaction for a single conversation are serialized
 *       with a per-key lock so concurrent turns can't interleave seq assignment.</li>
 * </ul>
 *
 * <h3>Bounded cache</h3>
 * A simple access-ordered LRU caps how many conversations are held in memory; evicting a
 * conversation only drops its cache entry — the durable copy remains in the DB and is reloaded on
 * next access.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ConversationStore {

    /** Max conversations kept in the in-memory cache (LRU-evicted beyond this). */
    private static final int MAX_CACHED_CONVERSATIONS = 500;

    private final ConversationTurnRepository repo;

    /** Immutable in-memory view of one turn (kept out of JPA entities to avoid detached-entity issues). */
    public record Turn(long seq, String role, String content, Instant createdAt) {}

    /** Access-ordered LRU cache: conversationId → ordered turns (oldest first). */
    private final Map<String, List<Turn>> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<Turn>> eldest) {
                    return size() > MAX_CACHED_CONVERSATIONS;
                }
            });

    /** Per-conversation locks to serialize seq assignment / compaction. */
    private final Map<String, ReentrantLock> locks = new java.util.concurrent.ConcurrentHashMap<>();

    private ReentrantLock lockFor(String conversationId) {
        return locks.computeIfAbsent(conversationId, k -> new ReentrantLock());
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Reads
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Ordered turns (oldest first) for a conversation. Cache-first; loads from DB on miss.
     * Returns an empty list for a null/blank id or an unknown conversation.
     */
    @Transactional(readOnly = true)
    public List<Turn> load(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) return List.of();
        List<Turn> cached = cache.get(conversationId);
        if (cached != null) {
            // Defensive copy so callers can't mutate the cached list.
            synchronized (cached) {
                return new ArrayList<>(cached);
            }
        }
        List<Turn> loaded = new ArrayList<>();
        for (ConversationTurn t : repo.findByConversationIdOrderBySeqAsc(conversationId)) {
            loaded.add(new Turn(t.getSeq(), t.getRole(), t.getContent(), t.getCreatedAt()));
        }
        cache.put(conversationId, new ArrayList<>(loaded));
        return loaded;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Writes (write-through)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Append a turn, assigning the next seq. Persists first (durable), then updates the cache.
     *
     * @return the assigned seq
     */
    @Transactional
    public long append(String conversationId, String role, String content) {
        if (conversationId == null || conversationId.isBlank()) {
            throw new IllegalArgumentException("conversationId is required");
        }
        ReentrantLock lock = lockFor(conversationId);
        lock.lock();
        try {
            long nextSeq = nextSeq(conversationId);
            ConversationTurn entity = ConversationTurn.builder()
                    .conversationId(conversationId)
                    .seq(nextSeq)
                    .role(role)
                    .content(content == null ? "" : content)
                    .createdAt(Instant.now())
                    .build();
            repo.save(entity);

            Turn turn = new Turn(nextSeq, role, entity.getContent(), entity.getCreatedAt());
            cache.compute(conversationId, (k, existing) -> {
                List<Turn> list = existing != null ? existing : loadFreshInto();
                list.add(turn);
                return list;
            });
            return nextSeq;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Append a turn and stamp it with the owning user id. All behaviour is identical to
     * {@link #append} — this overload simply sets {@code userId} on the persisted entity so
     * turns are user-attributable for the chat history API.
     *
     * <p>If {@code userId} is null, delegates to {@link #append(String, String, String)}.
     *
     * @param userId the authenticated user id (may be null — falls back to {@link #append})
     * @return the assigned seq
     */
    @Transactional
    public long appendWithUser(String conversationId, String role, String content, Long userId) {
        if (userId == null) {
            return append(conversationId, role, content);
        }
        if (conversationId == null || conversationId.isBlank()) {
            throw new IllegalArgumentException("conversationId is required");
        }
        ReentrantLock lock = lockFor(conversationId);
        lock.lock();
        try {
            long nextSeq = nextSeq(conversationId);
            ConversationTurn entity = ConversationTurn.builder()
                    .conversationId(conversationId)
                    .seq(nextSeq)
                    .role(role)
                    .content(content == null ? "" : content)
                    .createdAt(Instant.now())
                    .userId(userId)
                    .build();
            repo.save(entity);

            Turn turn = new Turn(nextSeq, role, entity.getContent(), entity.getCreatedAt());
            cache.compute(conversationId, (k, existing) -> {
                List<Turn> list = existing != null ? existing : loadFreshInto();
                list.add(turn);
                return list;
            });
            return nextSeq;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Compaction primitive: delete all turns with {@code seq < keepFromSeq} and insert a single
     * {@code summary} turn immediately before them (so the summary sorts ahead of the kept turns).
     *
     * <p>The summary is given a seq of {@code keepFromSeq - 1}, which is free because everything
     * below {@code keepFromSeq} is being removed. Persisted transactionally, then the cache is
     * rebuilt from the resulting DB state for that conversation.
     *
     * @param conversationId the conversation to compact
     * @param keepFromSeq    the seq of the oldest turn to KEEP verbatim
     * @param summaryText    the condensed synopsis of the removed older turns
     */
    @Transactional
    public void replaceOlderWithSummary(String conversationId, long keepFromSeq, String summaryText) {
        if (conversationId == null || conversationId.isBlank()) return;
        if (summaryText == null || summaryText.isBlank()) return;
        ReentrantLock lock = lockFor(conversationId);
        lock.lock();
        try {
            repo.deleteByConversationIdAndSeqBefore(conversationId, keepFromSeq);
            long summarySeq = keepFromSeq - 1;
            ConversationTurn summary = ConversationTurn.builder()
                    .conversationId(conversationId)
                    .seq(summarySeq)
                    .role("summary")
                    .content(summaryText)
                    .createdAt(Instant.now())
                    .build();
            repo.save(summary);

            // Rebuild the cache entry from durable state to stay authoritative after the delete+insert.
            List<Turn> rebuilt = new ArrayList<>();
            for (ConversationTurn t : repo.findByConversationIdOrderBySeqAsc(conversationId)) {
                rebuilt.add(new Turn(t.getSeq(), t.getRole(), t.getContent(), t.getCreatedAt()));
            }
            cache.put(conversationId, rebuilt);
            log.info("Compacted conversation {} — folded turns < seq {} into a summary (now {} turn(s))",
                    conversationId, keepFromSeq, rebuilt.size());
        } finally {
            lock.unlock();
        }
    }

    /** Drop a conversation entirely (DB + cache). */
    @Transactional
    public void clear(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) return;
        ReentrantLock lock = lockFor(conversationId);
        lock.lock();
        try {
            repo.deleteByConversationId(conversationId);
            cache.remove(conversationId);
        } finally {
            lock.unlock();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    /** Next seq for a conversation: prefer the cache tail, else the DB max, else 0. */
    private long nextSeq(String conversationId) {
        List<Turn> cached = cache.get(conversationId);
        if (cached != null && !cached.isEmpty()) {
            return cached.get(cached.size() - 1).seq() + 1;
        }
        Long max = repo.findMaxSeq(conversationId);
        return max == null ? 0L : max + 1L;
    }

    /** Fresh mutable list used when the cache had no entry during an append compute(). */
    private List<Turn> loadFreshInto() {
        return new ArrayList<>();
    }
}
