package co.ke.emtechhousee.emtr.ai.rag.conversation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages {@link ChatSession} lifecycle — creation, metadata updates, listing, search,
 * rename, delete, and context restoration after login.
 *
 * <p>All mutation methods enforce ownership: the caller must supply their own {@code userId}
 * and it must match the session's stored owner, otherwise an {@link AccessDeniedException}
 * is thrown (translated to HTTP 403 by Spring Security).
 *
 * <p>This service is intentionally thin on the AI pipeline side — it delegates all turn I/O
 * to {@link ConversationStore} and never touches the conversation memory cache directly.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ChatSessionService {

    /** Sessions older than this many days are eligible for hard-purge after soft-delete. */
    public static final int RETENTION_DAYS = 90;

    /** Max preview length stored in the session row. */
    private static final int PREVIEW_MAX_CHARS = 300;

    /** Max title length derived from the first user message. */
    private static final int TITLE_MAX_CHARS = 120;

    private final ChatSessionRepository sessionRepo;
    private final ConversationStore conversationStore;

    // ══════════════════════════════════════════════════════════════════════════
    // DTOs (inner records — avoids extra DTO files for a focused feature)
    // ══════════════════════════════════════════════════════════════════════════

    /** Lightweight session summary returned by list / search APIs. */
    public record ChatSessionDto(
            UUID id,
            String conversationId,
            String title,
            String preview,
            int turnCount,
            Instant createdAt,
            Instant updatedAt
    ) {}

    /** Single turn DTO returned by the history detail API. */
    public record TurnDto(long seq, String role, String content, Instant createdAt) {}

    /** DTO for context restoration after login. */
    public record SessionRestoreDto(String conversationId, ChatSessionDto session, List<TurnDto> turns) {}

    // ══════════════════════════════════════════════════════════════════════════
    // Write path (called by AiChatHandler)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Register a new session or touch an existing one (increment turnCount + updatedAt).
     * Safe to call on every user turn — idempotent and best-effort (never throws).
     *
     * @param conversationId stable conversation key
     * @param userId         authenticated user id
     * @param firstMessage   the user's first message (used to auto-derive the title on creation)
     */
    @Transactional
    public void registerOrTouch(String conversationId, Long userId, String firstMessage) {
        if (conversationId == null || userId == null) return;
        try {
            Optional<ChatSession> existing = sessionRepo.findByConversationId(conversationId);
            if (existing.isPresent()) {
                ChatSession s = existing.get();
                s.setTurnCount(s.getTurnCount() + 1);
                // updatedAt is handled by @PreUpdate
                sessionRepo.save(s);
            } else {
                String title = deriveTitle(firstMessage);
                ChatSession s = ChatSession.builder()
                        .conversationId(conversationId)
                        .userId(userId)
                        .title(title)
                        .turnCount(1)
                        .build();
                try {
                    sessionRepo.save(s);
                } catch (DataIntegrityViolationException dup) {
                    // Race: another thread created the session between our check and insert.
                    // Fall through — the session exists, nothing to do.
                    log.debug("registerOrTouch: duplicate session for {} — ignoring", conversationId);
                }
            }
        } catch (Exception e) {
            // Never let session management break the AI pipeline.
            log.warn("registerOrTouch failed for conversation {}: {}", conversationId, e.getMessage());
        }
    }

    /**
     * Set the preview text from the assistant reply, only if no preview has been stored yet.
     * Called by {@link co.ke.emtechhousee.emtr.ai.rag.handler.AiChatHandler} appendAssistantTurn.
     * Best-effort — never throws.
     */
    @Transactional
    public void updatePreviewIfAbsent(String conversationId, String assistantReply) {
        if (conversationId == null || assistantReply == null || assistantReply.isBlank()) return;
        try {
            sessionRepo.findByConversationId(conversationId).ifPresent(s -> {
                if (s.getPreview() == null || s.getPreview().isBlank()) {
                    s.setPreview(truncate(assistantReply, PREVIEW_MAX_CHARS));
                    sessionRepo.save(s);
                }
            });
        } catch (Exception e) {
            log.warn("updatePreviewIfAbsent failed for conversation {}: {}", conversationId, e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Read path (called by ChatHistoryController)
    // ══════════════════════════════════════════════════════════════════════════

    /** Paginated list of active sessions for a user, newest first. */
    @Transactional(readOnly = true)
    public Page<ChatSessionDto> listSessions(Long userId, Pageable pageable) {
        return sessionRepo
                .findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(userId, pageable)
                .map(this::toDto);
    }

    /** Case-insensitive title search within a user's active sessions. */
    @Transactional(readOnly = true)
    public Page<ChatSessionDto> searchSessions(Long userId, String keyword, Pageable pageable) {
        return sessionRepo.searchByTitle(userId, keyword, pageable).map(this::toDto);
    }

    /**
     * Retrieve session metadata. Throws {@link AccessDeniedException} if the session belongs
     * to a different user. Returns empty if the session is soft-deleted or not found.
     */
    @Transactional(readOnly = true)
    public Optional<ChatSessionDto> getSession(String conversationId, Long userId) {
        return sessionRepo.findByConversationId(conversationId)
                .map(s -> {
                    // Ownership is always checked first — before the deletedAt filter — so that a
                    // non-owner can never distinguish "deleted" from "never existed" via a 404 vs 403.
                    requireOwner(s, userId);
                    if (s.getDeletedAt() != null) return null; // soft-deleted for the owner
                    return toDto(s);
                });
    }

    /**
     * Full turn history for a conversation, oldest-first. Loaded from {@link ConversationStore}
     * cache (fast path — avoids a separate DB query when the conversation is warm).
     * Ownership is enforced via the session row.
     */
    @Transactional(readOnly = true)
    public List<TurnDto> restoreSessionContext(String conversationId, Long userId) {
        ChatSession s = requireSession(conversationId);
        requireOwner(s, userId);
        return conversationStore.load(conversationId).stream()
                .map(t -> new TurnDto(t.seq(), t.role(), t.content(), t.createdAt()))
                .toList();
    }

    /**
     * Internal use: build context for prompt assembly. Same as restoreSessionContext.
     */
    @Transactional(readOnly = true)
    public List<TurnDto> buildContextForPrompt(String conversationId, Long userId) {
        return restoreSessionContext(conversationId, userId);
    }

    /**
     * Returns the most recently active session's conversationId and its turns, so the frontend
     * can restore the chat window after login. Returns empty if the user has no prior sessions.
     */
    @Transactional(readOnly = true)
    public Optional<SessionRestoreDto> restoreLatestSession(Long userId) {
        Pageable first = PageRequest.of(0, 1);
        Page<ChatSession> page =
                sessionRepo.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(userId, first);
        if (page.isEmpty()) return Optional.empty();
        ChatSession s = page.getContent().get(0);
        List<TurnDto> turns = conversationStore.load(s.getConversationId()).stream()
                .map(t -> new TurnDto(t.seq(), t.role(), t.content(), t.createdAt()))
                .toList();
        return Optional.of(new SessionRestoreDto(s.getConversationId(), toDto(s), turns));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Mutations (rename, delete, bulk delete)
    // ══════════════════════════════════════════════════════════════════════════

    /** Rename a session. Throws AccessDeniedException if not owner. */
    @Transactional
    public ChatSessionDto renameSession(String conversationId, Long userId, String newTitle) {
        ChatSession s = requireSession(conversationId);
        requireOwner(s, userId);
        s.setTitle(truncate(newTitle, TITLE_MAX_CHARS));
        return toDto(sessionRepo.save(s));
    }

    /**
     * Soft-delete a session and clear its in-memory conversation store entry.
     * The underlying {@link ConversationTurn} rows are NOT deleted — they remain for audit.
     * Hard purge is a future scheduled job gated by RETENTION_DAYS.
     */
    @Transactional
    public void deleteSession(String conversationId, Long userId) {
        ChatSession s = requireSession(conversationId);
        requireOwner(s, userId);
        s.setDeletedAt(Instant.now());
        sessionRepo.save(s);
        conversationStore.clear(conversationId);
        log.info("Chat session soft-deleted: conversationId={}, userId={}", conversationId, userId);
    }

    /**
     * Soft-delete all active sessions for a user (called at logout).
     * Clears the in-memory store entries for each conversation.
     * Best-effort per session — a failure on one does not abort the rest.
     */
    @Transactional
    public void bulkDeleteUserSessions(Long userId) {
        List<String> cids = sessionRepo.findConversationIdsByUserId(userId);
        for (String cid : cids) {
            try {
                deleteSession(cid, userId);
            } catch (Exception e) {
                log.warn("bulkDeleteUserSessions: failed to delete session {} for user {}: {}",
                        cid, userId, e.getMessage());
            }
        }
        log.info("bulkDeleteUserSessions: cleared {} session(s) for userId={}", cids.size(), userId);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private ChatSession requireSession(String conversationId) {
        return sessionRepo.findByConversationId(conversationId)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException(
                        "Chat session not found: " + conversationId));
    }

    private void requireOwner(ChatSession session, Long userId) {
        if (!session.getUserId().equals(userId)) {
            throw new AccessDeniedException("Not authorized to access this chat session");
        }
    }

    private ChatSessionDto toDto(ChatSession s) {
        return new ChatSessionDto(
                s.getId(), s.getConversationId(), s.getTitle(),
                s.getPreview(), s.getTurnCount(), s.getCreatedAt(), s.getUpdatedAt());
    }

    private static String deriveTitle(String firstMessage) {
        if (firstMessage == null || firstMessage.isBlank()) return "New conversation";
        return truncate(firstMessage.strip(), TITLE_MAX_CHARS);
    }

    private static String truncate(String s, int maxChars) {
        if (s == null) return null;
        return s.length() <= maxChars ? s : s.substring(0, maxChars - 1) + "\u2026";
    }
}
