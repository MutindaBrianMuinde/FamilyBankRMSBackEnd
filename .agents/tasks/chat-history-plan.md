# Implementation Plan — AI Chat History & Conversation Management

**Branch:** create a new feature branch off the current HEAD before starting.  
**Constraint:** this is additive only. The existing AI pipeline logic (ConversationStore,
ConversationCompactionService, AiChatHandler chat paths, all execution paths) must remain unchanged.

---

## Context notes (from codebase exploration)

- **Build / test**: `./gradlew build` to compile; `./gradlew test` to run the test suite (JUnit 5, configured to include `**/*Tests.class`).
- **Package root**: `co.ke.emtechhousee.emtr`
- **AI sub-package**: `co.ke.emtechhousee.emtr.ai.rag.conversation` for all new conversation-related files.
- **Principal type**: `SecurityContextHolder.getContext().getAuthentication()` returns a `CustomAuthenticationToken`; calling `.getPrincipal()` on it returns a `User` (entity with `Long id`). That is how every other REST controller resolves the authenticated user.
- **agentAuthContext.xUserId()**: already the String representation of `User.id` — parse with `Long.parseLong(xUserId)` (wrap in try/catch; returns null on failure). This is used in the WebSocket handler where there is no `SecurityContextHolder`.
- **Response pattern**: `ResponseEntity<ApiResponse<T>>` using `ResponseBuilder.success(data, message)` and `ResponseBuilder.paged(page)` — matches `AiAdminController`.
- **Paging**: `ResponseBuilder.paged(Page<T>)` overload exists; use Spring Data `Pageable` + `Page`.
- **SQL migration**: the project uses hand-crafted `.sql` files under `src/main/resources/` (convention: `db-migration-<description>.sql`) run manually/before deploy. `spring.jpa.hibernate.ddl-auto` is `update` in dev, so Hibernate creates tables from entity annotations automatically in dev. Both approaches are used; create the SQL migration file for production parity.
- **Lombok**: used everywhere — `@Data`, `@Builder`, `@NoArgsConstructor`, `@AllArgsConstructor`, `@RequiredArgsConstructor`, `@Slf4j`.
- **ConversationStore.append() signature** (existing): `append(String conversationId, String role, String content): long`. Do NOT change this. Add an overload only.
- **GeneralHttpFilters**: the new chat-history routes require only `.authenticated()` (not a custom policy), matching the pattern of the `.anyRequest().authenticated()` catch-all. Register them explicitly before the catch-all so their HTTP method granularity is clear.
- **Soft-delete pattern**: use a nullable `deletedAt` Instant column (matches `User.deletedDate` Timestamp pattern adapted to Instant for the AI layer, consistent with the conversation turn's `createdAt Instant`).

---

## Implementation order

Dependencies flow in this direction:
1. Schema (SQL migration) — no Java dependencies.
2. `ConversationTurn` field addition — entity, no service dependencies.
3. `ConversationTurnRepository` query — depends on (2).
4. `ChatSession` entity — no service dependencies.
5. `ChatSessionRepository` — depends on (4).
6. `ConversationStore.appendWithUser` overload — depends on (2).
7. `ChatSessionService` — depends on (4), (5), (6).
8. `AiChatHandler` surgical modification — depends on (7).
9. `ChatHistoryController` — depends on (7).
10. `GeneralHttpFilters` route registration — depends on (9).

---

- [ ] 1. **Create the SQL migration script** for the two new schema changes.

  Add nullable `user_id BIGINT` to `ai_conversation_turn`, and create the new `ai_chat_session` table.
  The script must be safe to run on an existing database (use `IF NOT EXISTS` / `ADD COLUMN IF NOT EXISTS`).

  File: `src/main/resources/db-migration-ai-chat-history.sql`

  Contents:
  ```sql
  -- Phase: AI chat history — user ownership + session index
  
  -- 1. Add nullable user_id to existing conversation turn table (back-fills NULL for prior anonymous turns)
  ALTER TABLE ai_conversation_turn ADD COLUMN IF NOT EXISTS user_id BIGINT;
  
  -- Index for per-user turn queries used by ChatSessionService.buildContextForPrompt
  CREATE INDEX IF NOT EXISTS idx_ai_conv_turn_user_id
      ON ai_conversation_turn (user_id)
      WHERE user_id IS NOT NULL;
  
  -- 2. Chat session index table (one row per conversation, owned by a user)
  CREATE TABLE IF NOT EXISTS ai_chat_session (
      id              UUID        PRIMARY KEY,
      conversation_id VARCHAR(64) NOT NULL,
      user_id         BIGINT      NOT NULL,
      title           VARCHAR(255),
      preview         VARCHAR(512),
      turn_count      INTEGER     NOT NULL DEFAULT 0,
      created_at      TIMESTAMP   NOT NULL,
      updated_at      TIMESTAMP   NOT NULL,
      deleted_at      TIMESTAMP
  );
  
  CREATE UNIQUE INDEX IF NOT EXISTS uq_ai_chat_session_conv_id
      ON ai_chat_session (conversation_id);
  
  CREATE INDEX IF NOT EXISTS idx_ai_chat_session_user_deleted
      ON ai_chat_session (user_id, deleted_at);
  
  CREATE INDEX IF NOT EXISTS idx_ai_chat_session_title_trgm
      ON ai_chat_session USING gin (title gin_trgm_ops);
  ```

  > Note: the trigram index requires `pg_trgm` extension. Add `CREATE EXTENSION IF NOT EXISTS pg_trgm;`
  > at the top of the script. If the production DB doesn't have superuser rights, omit that index and
  > implement title search with `ILIKE` in the JPQL query instead (the plan item for
  > `ChatSessionRepository` covers both options).

  Verify: `./gradlew build` — compiles cleanly (no Java changes yet, just a resource file).

---

- [ ] 2. **Add nullable `userId` field and backfill query to `ConversationTurn`**.

  Add `@Column(name = "user_id") private Long userId;` to the entity (nullable, no `nullable = false`).
  Hibernate `ddl-auto=update` picks this up in dev. In prod, step 1's SQL migration adds the column first.

  Also add a `backfillUserId` JPQL update query to the repository so existing anonymous rows can be
  associated if needed (called nowhere automatically — it exists for ops use / data migration tooling).

  Files to modify:
  - `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ConversationTurn.java`
  - `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ConversationTurnRepository.java`

  `ConversationTurn.java` change — add inside the class body, after `createdAt`:
  ```java
  /**
   * Owning user id (nullable — anonymous / pre-history turns have no owner).
   * Set by {@link ConversationStore#appendWithUser} when a userId is known.
   */
  @Column(name = "user_id")
  private Long userId;
  ```

  `ConversationTurnRepository.java` additions:
  ```java
  /** All turns belonging to a user, ordered oldest-first across all their conversations. */
  List<ConversationTurn> findByUserIdOrderByCreatedAtAsc(Long userId);

  /** Backfill: associate all existing turns for a conversationId with a userId. */
  @Modifying
  @Query("update ConversationTurn t set t.userId = :uid where t.conversationId = :cid and t.userId is null")
  int backfillUserId(@Param("cid") String conversationId, @Param("uid") Long userId);
  ```

  Verify: `./gradlew build` — compiles cleanly.

---

- [ ] 3. **Create `ChatSession` entity** (table `ai_chat_session`).

  New file. Follows the same style as `ConversationTurn` (UUID PK, Instant timestamps, Lombok).
  `deletedAt` nullable — null means active; non-null means soft-deleted.
  `title` auto-derived from the first user message (truncated to 120 chars) if not set by the user.
  `preview` stores up to 300 chars of the most recent assistant reply.

  File to create:
  `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ChatSession.java`

  ```java
  package co.ke.emtechhousee.emtr.ai.rag.conversation;

  import jakarta.persistence.*;
  import lombok.*;

  import java.time.Instant;
  import java.util.UUID;

  /**
   * Index record for a user's AI chat session. One row per conversation — keyed by the same
   * stable {@code conversationId} used by {@link ConversationTurn}. Provides title, preview,
   * turn count, and soft-delete support for the chat history API.
   *
   * <p>Created (or touched) on the first message of a new conversation by
   * {@link ChatSessionService#registerOrTouch}. Never mutated by the core AI pipeline
   * directly — only via {@link ChatSessionService}.
   */
  @Entity
  @Table(name = "ai_chat_session",
         indexes = {
             @Index(name = "uq_ai_chat_session_conv_id",   columnList = "conversation_id", unique = true),
             @Index(name = "idx_ai_chat_session_user_del",  columnList = "user_id, deleted_at")
         })
  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public class ChatSession {

      @Id
      @GeneratedValue(strategy = GenerationType.UUID)
      @Column(updatable = false, nullable = false)
      private UUID id;

      @Column(name = "conversation_id", nullable = false, length = 64, unique = true, updatable = false)
      private String conversationId;

      /** FK to user_config.id — the authenticated user who owns this conversation. */
      @Column(name = "user_id", nullable = false, updatable = false)
      private Long userId;

      /** Human-readable title, auto-derived from the first user message or set via PATCH. */
      @Column(name = "title", length = 255)
      private String title;

      /**
       * Short preview of the latest assistant reply (≤300 chars).
       * Set once by {@link ChatSessionService#updatePreviewIfAbsent}; not updated on every turn
       * to avoid a write on every response.
       */
      @Column(name = "preview", length = 512)
      private String preview;

      /** Count of persisted turns (user + assistant, not summaries). Incremented on each append. */
      @Column(name = "turn_count", nullable = false)
      private int turnCount;

      @Column(name = "created_at", nullable = false, updatable = false)
      private Instant createdAt;

      @Column(name = "updated_at", nullable = false)
      private Instant updatedAt;

      /** Null = active; non-null = soft-deleted at this instant. */
      @Column(name = "deleted_at")
      private Instant deletedAt;

      @PrePersist
      void onCreate() {
          Instant now = Instant.now();
          if (createdAt == null) createdAt = now;
          if (updatedAt == null) updatedAt = now;
      }

      @PreUpdate
      void onUpdate() {
          updatedAt = Instant.now();
      }
  }
  ```

  Verify: `./gradlew build` — compiles cleanly.

---

- [ ] 4. **Create `ChatSessionRepository`**.

  New file. `JpaRepository<ChatSession, UUID>` with the five queries needed by the service.
  For title search: use `LOWER(s.title) LIKE LOWER(CONCAT('%', :q, '%'))` (JPQL ILIKE equivalent)
  to avoid requiring `pg_trgm` as a hard dependency. This is safe and correct for all supported DBs
  (PostgreSQL, Oracle, SQL Server are all in the runtime classpath).

  File to create:
  `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ChatSessionRepository.java`

  ```java
  package co.ke.emtechhousee.emtr.ai.rag.conversation;

  import org.springframework.data.domain.Page;
  import org.springframework.data.domain.Pageable;
  import org.springframework.data.jpa.repository.JpaRepository;
  import org.springframework.data.jpa.repository.Query;
  import org.springframework.data.repository.query.Param;
  import org.springframework.stereotype.Repository;

  import java.util.List;
  import java.util.Optional;
  import java.util.UUID;

  @Repository
  public interface ChatSessionRepository extends JpaRepository<ChatSession, UUID> {

      /** Lookup by conversationId (unique). */
      Optional<ChatSession> findByConversationId(String conversationId);

      /** Active sessions for a user, newest first. */
      Page<ChatSession> findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(Long userId, Pageable pageable);

      /** Full-text title search (case-insensitive LIKE) across a user's active sessions. */
      @Query("""
              select s from ChatSession s
              where s.userId = :uid
                and s.deletedAt is null
                and LOWER(s.title) like LOWER(CONCAT('%', :q, '%'))
              order by s.updatedAt desc
              """)
      Page<ChatSession> searchByTitle(@Param("uid") Long userId, @Param("q") String query, Pageable pageable);

      /** Count active sessions for a user (used by retention / quota checks). */
      long countByUserIdAndDeletedAtIsNull(Long userId);

      /** All active conversationIds for a user (used by bulkDeleteUserSessions). */
      @Query("select s.conversationId from ChatSession s where s.userId = :uid and s.deletedAt is null")
      List<String> findConversationIdsByUserId(@Param("uid") Long userId);
  }
  ```

  Verify: `./gradlew build` — compiles cleanly.

---

- [ ] 5. **Add `appendWithUser` overload to `ConversationStore`**.

  Add a new public method `appendWithUser(String conversationId, String role, String content, Long userId): long`
  that delegates to the same internal logic as `append()` but sets `userId` on the entity before saving.
  The existing `append()` method body must remain byte-for-byte unchanged — only add the new overload
  and a small private helper to avoid duplicating the entity-build code.

  Design decision: rather than refactoring `append()` to call the overload (which would change its call
  stack and risk touching existing tests), extract the entity-persist-and-cache step into a private
  `persistTurn(ConversationTurn entity): long` helper, then have both methods call it. This is a safe
  internal refactor with no behavior change for existing callers.

  File to modify:
  `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ConversationStore.java`

  Changes:
  1. Keep the existing `append(String, String, String)` method signature and javadoc untouched.
  2. Add after `append()`:
     ```java
     /**
      * Append a turn and stamp it with the owning user id. All behaviour is identical to
      * {@link #append} — this overload simply sets {@code userId} on the persisted entity so
      * turns are user-attributable for the chat history API.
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
     ```

  Verify: `./gradlew build` — compiles cleanly; existing `ConversationStoreTests` (if any) still pass.
  Run: `./gradlew test --tests "co.ke.emtechhousee.emtr.ai.*"` — all existing AI tests pass.

---

- [ ] 6. **Create `ChatSessionService`**.

  New file. This is the central service for all chat history operations. It is injected into
  `AiChatHandler` (step 7) and `ChatHistoryController` (step 8).

  Design decisions:
  - Ownership is enforced in every mutation method by comparing the caller's `userId` against
    `session.getUserId()`. Throw `org.springframework.security.access.AccessDeniedException` on mismatch
    — Spring Security's exception handling translates this to 403 automatically.
  - `RETENTION_DAYS = 90`: sessions with `createdAt` older than 90 days and already soft-deleted are
    candidates for hard purge (a scheduled job in a future phase). The constant is defined here as a
    reminder but no scheduler is wired in this plan (additive-only constraint).
  - `registerOrTouch`: idempotent — creates the session row if not present, otherwise updates `updatedAt`
    and increments `turnCount` atomically. Uses `@Transactional` to avoid a race between the existence
    check and the insert. If a unique-constraint race occurs (two simultaneous first messages on the same
    conversationId), the second save catches `DataIntegrityViolationException` and falls through to a no-op.
  - `buildContextForPrompt`: returns a list of `TurnDto` from `ConversationStore.load()` (cache-first) —
    does NOT hit the DB directly. This keeps context-building on the fast path.
  - `restoreSessionContext`: called on login to load the most recent active session's turns. Returns the
    conversationId and turns list so the frontend can re-hydrate the chat window.

  File to create:
  `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ChatSessionService.java`

  ```java
  package co.ke.emtechhousee.emtr.ai.rag.conversation;

  import lombok.RequiredArgsConstructor;
  import lombok.extern.slf4j.Slf4j;
  import org.springframework.dao.DataIntegrityViolationException;
  import org.springframework.data.domain.Page;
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
      private static final int TITLE_MAX_CHARS   = 120;

      private final ChatSessionRepository sessionRepo;
      private final ConversationStore conversationStore;

      // ══════════════════════════════════════════════════════════════════════════
      // DTOs (inner records — avoids extra DTO files for a focused feature)
      // ══════════════════════════════════════════════════════════════════════════

      /** Lightweight session summary returned by list / search APIs. */
      public record ChatSessionDto(
              UUID   id,
              String conversationId,
              String title,
              String preview,
              int    turnCount,
              Instant createdAt,
              Instant updatedAt
      ) {}

      /** Single turn DTO returned by the history detail API. */
      public record TurnDto(long seq, String role, String content, Instant createdAt) {}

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
                  s.setUpdatedAt(Instant.now());
                  sessionRepo.save(s);
              } else {
                  String title = deriveTitle(firstMessage);
                  ChatSession s = ChatSession.builder()
                          .conversationId(conversationId)
                          .userId(userId)
                          .title(title)
                          .turnCount(1)
                          .createdAt(Instant.now())
                          .updatedAt(Instant.now())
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
       * Called by {@link co.ke.emtechhousee.emtr.ai.rag.handler.AiChatHandler#appendAssistantTurn}.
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
      public Page<ChatSessionDto> listSessions(Long userId, Pageable pageable) {
          return sessionRepo.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(userId, pageable)
                  .map(this::toDto);
      }

      /** Case-insensitive title search within a user's active sessions. */
      public Page<ChatSessionDto> searchSessions(Long userId, String query, Pageable pageable) {
          return sessionRepo.searchByTitle(userId, query, pageable).map(this::toDto);
      }

      /**
       * Retrieve session metadata. Throws {@link AccessDeniedException} if the session belongs
       * to a different user.
       */
      public ChatSession getSession(String conversationId, Long userId) {
          ChatSession s = requireSession(conversationId);
          requireOwner(s, userId);
          return s;
      }

      /**
       * Full turn history for a conversation, oldest-first. Loaded from {@link ConversationStore}
       * cache (fast path — avoids a separate DB query when the conversation is warm).
       * Ownership is enforced via the session row.
       */
      public List<TurnDto> buildContextForPrompt(String conversationId, Long userId) {
          getSession(conversationId, userId); // ownership check
          return conversationStore.load(conversationId).stream()
                  .map(t -> new TurnDto(t.seq(), t.role(), t.content(), t.createdAt()))
                  .toList();
      }

      /**
       * Returns the most recently active session's conversationId and its turns, so the frontend
       * can restore the chat window after login. Returns empty if the user has no prior sessions.
       */
      public Optional<SessionRestoreDto> restoreSessionContext(Long userId) {
          Pageable first = org.springframework.data.domain.PageRequest.of(0, 1);
          Page<ChatSession> page =
                  sessionRepo.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(userId, first);
          if (page.isEmpty()) return Optional.empty();
          ChatSession s = page.getContent().get(0);
          List<TurnDto> turns = conversationStore.load(s.getConversationId()).stream()
                  .map(t -> new TurnDto(t.seq(), t.role(), t.content(), t.createdAt()))
                  .toList();
          return Optional.of(new SessionRestoreDto(s.getConversationId(), toDto(s), turns));
      }

      /** DTO for context restoration after login. */
      public record SessionRestoreDto(String conversationId, ChatSessionDto session, List<TurnDto> turns) {}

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
          return s.length() <= maxChars ? s : s.substring(0, maxChars - 1) + "…";
      }
  }
  ```

  Verify: `./gradlew build` — compiles cleanly.

---

- [ ] 7. **Modify `AiChatHandler` surgically** — inject `ChatSessionService`, wire user-turn
  registration, and update the assistant-turn appender.

  This is the most sensitive step. Make the smallest possible changes:
  1. Add `ChatSessionService chatSessionService;` to the final-field injection list (Lombok
     `@RequiredArgsConstructor` will pick it up automatically — just add the field declaration).
  2. Add a private helper `parseUserId(AgentAuthContext)` that returns `Long` (null-safe).
  3. In `handleChat()`, immediately after the existing `conversationStore.append(conversationId, "user",
     message.getQuestion())` call and inside the same try/catch block, add:
     ```java
     Long userId = parseUserId(authContext);
     if (userId != null) {
         chatSessionService.registerOrTouch(conversationId, userId, message.getQuestion());
     }
     ```
  4. Replace the existing `conversationStore.append(conversationId, "user", message.getQuestion())`
     call with `conversationStore.appendWithUser(conversationId, "user", message.getQuestion(), parseUserId(authContext))`.
     (The two changes in items 3+4 are combined: change the append call and add the registerOrTouch
     immediately after, still inside the try/catch.)
  5. In `appendAssistantTurn()`, after the existing `conversationStore.append(conversationId, "assistant", content)` call,
     add a best-effort `chatSessionService.updatePreviewIfAbsent(conversationId, content)`.
     Wrap in a try/catch that only logs a warning on failure (mirror the existing pattern).

  File to modify:
  `src/main/java/co/ke/emtechhousee/emtr/ai/rag/handler/AiChatHandler.java`

  Exact changes:

  **A.** After the last existing `private final` field declaration, add:
  ```java
  private final ChatSessionService chatSessionService;
  ```

  **B.** Replace the user-turn append block (inside `handleChat`, inside the try/catch for conversation memory):
  ```java
  // Before:
  conversationStore.append(conversationId, "user", message.getQuestion());
  compactionService.maybeCompact(conversationId);

  // After:
  Long chatUserId = parseUserId(authContext);
  conversationStore.appendWithUser(conversationId, "user", message.getQuestion(), chatUserId);
  compactionService.maybeCompact(conversationId);
  if (chatUserId != null) {
      chatSessionService.registerOrTouch(conversationId, chatUserId, message.getQuestion());
  }
  ```

  **C.** Replace `appendAssistantTurn`:
  ```java
  private void appendAssistantTurn(String conversationId, String content) {
      if (content == null || content.isBlank()) return;
      try {
          conversationStore.append(conversationId, "assistant", content);
          chatSessionService.updatePreviewIfAbsent(conversationId, content);
      } catch (Exception e) {
          log.warn("Failed to persist assistant turn for conversation {}: {}", conversationId, e.getMessage());
      }
  }
  ```

  **D.** Add the `parseUserId` helper at the bottom of the class (before the closing `}`):
  ```java
  /**
   * Parse the numeric user id from the WebSocket auth context. Returns null if the context
   * is absent or the id cannot be parsed — in that case the turn is stored anonymously.
   */
  private Long parseUserId(co.ke.emtechhousee.emtr.ai.rag.execution.AgentAuthContext authContext) {
      if (authContext == null || authContext.xUserId() == null) return null;
      try {
          return Long.parseLong(authContext.xUserId());
      } catch (NumberFormatException e) {
          log.debug("Could not parse xUserId '{}' as Long", authContext.xUserId());
          return null;
      }
  }
  ```

  Verify: `./gradlew build` — compiles cleanly.
  Run: `./gradlew test --tests "co.ke.emtechhousee.emtr.ai.*"` — all existing AI tests pass unchanged.

---

- [ ] 8. **Create `ChatHistoryController`**.

  New REST controller at base path `/api/v1/ai/chat-history`. Follows the exact same style as
  `AiAdminController` (Lombok, `ResponseBuilder`, `ApiResponse<T>`). The authenticated user's id
  is resolved from `SecurityContextHolder` using the `CustomAuthenticationToken` → `User.getId()`
  pattern used throughout the project.

  Design decision: resolve userId via a private helper `currentUserId()` that casts the principal to
  `co.ke.emtechhousee.emtr.Auth.User.User` and returns its `id`. This is consistent with how every other
  controller in the project accesses the authenticated user — no additional dependency needed.

  File to create:
  `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ChatHistoryController.java`

  ```java
  package co.ke.emtechhousee.emtr.ai.rag.conversation;

  import co.ke.emtechhousee.emtr.Auth.User.User;
  import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
  import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
  import lombok.RequiredArgsConstructor;
  import lombok.extern.slf4j.Slf4j;
  import org.springframework.data.domain.Page;
  import org.springframework.data.domain.PageRequest;
  import org.springframework.data.domain.Pageable;
  import org.springframework.http.HttpStatus;
  import org.springframework.http.ResponseEntity;
  import org.springframework.security.core.context.SecurityContextHolder;
  import org.springframework.web.bind.annotation.*;

  import java.util.List;
  import java.util.Optional;

  /**
   * REST API for AI chat history.
   *
   * <p>All endpoints require authentication (registered in {@link
   * co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.GeneralHttpFilters}).
   * Ownership of sessions is enforced at the service layer — a user can only access their own sessions.
   *
   * <h3>Endpoints</h3>
   * <ul>
   *   <li>GET  /api/v1/ai/chat-history           — list sessions (paginated, optional ?q= search)</li>
   *   <li>GET  /api/v1/ai/chat-history/{cid}      — full turn history for a conversation</li>
   *   <li>GET  /api/v1/ai/chat-history/{cid}/meta — session metadata only</li>
   *   <li>PATCH /api/v1/ai/chat-history/{cid}/title — rename a session</li>
   *   <li>DELETE /api/v1/ai/chat-history/{cid}    — soft-delete a session</li>
   *   <li>POST /api/v1/ai/chat-history/logout-cleanup — bulk soft-delete all user sessions (logout)</li>
   * </ul>
   */
  @RestController
  @RequestMapping("/api/v1/ai/chat-history")
  @RequiredArgsConstructor
  @Slf4j
  public class ChatHistoryController {

      private final ChatSessionService chatSessionService;

      // ── Request body for PATCH /title ─────────────────────────────────────
      public record RenameRequest(String title) {}

      // ──────────────────────────────────────────────────────────────────────
      // GET /api/v1/ai/chat-history
      // ──────────────────────────────────────────────────────────────────────

      /**
       * List or search the authenticated user's active chat sessions.
       *
       * @param q    optional title search query (omit or blank = list all)
       * @param page 0-based page number (default 0)
       * @param size page size (default 20)
       */
      @GetMapping
      public ResponseEntity<ApiResponse<?>> listSessions(
              @RequestParam(required = false) String q,
              @RequestParam(defaultValue = "0")  int page,
              @RequestParam(defaultValue = "20") int size) {
          Long userId = currentUserId();
          Pageable pageable = PageRequest.of(page, size);
          Page<ChatSessionService.ChatSessionDto> result = (q != null && !q.isBlank())
                  ? chatSessionService.searchSessions(userId, q, pageable)
                  : chatSessionService.listSessions(userId, pageable);
          return ResponseEntity.ok(ResponseBuilder.paged(result));
      }

      // ──────────────────────────────────────────────────────────────────────
      // GET /api/v1/ai/chat-history/{conversationId}
      // ──────────────────────────────────────────────────────────────────────

      /** Full turn-by-turn history for a conversation. */
      @GetMapping("/{conversationId}")
      public ResponseEntity<ApiResponse<List<ChatSessionService.TurnDto>>> getTurns(
              @PathVariable String conversationId) {
          Long userId = currentUserId();
          List<ChatSessionService.TurnDto> turns = chatSessionService.buildContextForPrompt(conversationId, userId);
          return ResponseEntity.ok(ResponseBuilder.success(turns,
                  turns.isEmpty() ? "No turns found" : turns.size() + " turn(s) found"));
      }

      // ──────────────────────────────────────────────────────────────────────
      // GET /api/v1/ai/chat-history/{conversationId}/meta
      // ──────────────────────────────────────────────────────────────────────

      /** Session metadata (title, preview, turnCount, timestamps) without the full turn list. */
      @GetMapping("/{conversationId}/meta")
      public ResponseEntity<ApiResponse<ChatSession>> getSessionMeta(
              @PathVariable String conversationId) {
          Long userId = currentUserId();
          ChatSession session = chatSessionService.getSession(conversationId, userId);
          return ResponseEntity.ok(ResponseBuilder.success(session, "Session found"));
      }

      // ──────────────────────────────────────────────────────────────────────
      // PATCH /api/v1/ai/chat-history/{conversationId}/title
      // ──────────────────────────────────────────────────────────────────────

      /** Rename a session. */
      @PatchMapping("/{conversationId}/title")
      public ResponseEntity<ApiResponse<ChatSessionService.ChatSessionDto>> renameSession(
              @PathVariable String conversationId,
              @RequestBody RenameRequest body) {
          Long userId = currentUserId();
          ChatSessionService.ChatSessionDto updated =
                  chatSessionService.renameSession(conversationId, userId, body.title());
          return ResponseEntity.ok(ResponseBuilder.success(updated, "Session renamed"));
      }

      // ──────────────────────────────────────────────────────────────────────
      // DELETE /api/v1/ai/chat-history/{conversationId}
      // ──────────────────────────────────────────────────────────────────────

      /** Soft-delete a session (and clear its in-memory store entry). */
      @DeleteMapping("/{conversationId}")
      public ResponseEntity<ApiResponse<Void>> deleteSession(@PathVariable String conversationId) {
          Long userId = currentUserId();
          chatSessionService.deleteSession(conversationId, userId);
          return ResponseEntity.ok(ResponseBuilder.success(null, "Session deleted"));
      }

      // ──────────────────────────────────────────────────────────────────────
      // POST /api/v1/ai/chat-history/logout-cleanup
      // ──────────────────────────────────────────────────────────────────────

      /**
       * Bulk soft-delete all active sessions for the authenticated user.
       * Called by the frontend at logout to clear the in-memory conversation store and
       * mark all sessions as ended. Best-effort — partial failures are logged but don't fail the call.
       */
      @PostMapping("/logout-cleanup")
      public ResponseEntity<ApiResponse<Void>> logoutCleanup() {
          Long userId = currentUserId();
          chatSessionService.bulkDeleteUserSessions(userId);
          return ResponseEntity.ok(ResponseBuilder.success(null, "Sessions cleared"));
      }

      // ──────────────────────────────────────────────────────────────────────
      // GET /api/v1/ai/chat-history/restore  (session restoration after login)
      // ──────────────────────────────────────────────────────────────────────

      /**
       * Returns the most recent active session's turns and metadata so the frontend can restore
       * the chat window after login. Returns 204 No Content if the user has no prior sessions.
       */
      @GetMapping("/restore")
      public ResponseEntity<ApiResponse<ChatSessionService.SessionRestoreDto>> restoreSession() {
          Long userId = currentUserId();
          Optional<ChatSessionService.SessionRestoreDto> restored =
                  chatSessionService.restoreSessionContext(userId);
          if (restored.isEmpty()) {
              return ResponseEntity.status(HttpStatus.NO_CONTENT)
                      .body(ResponseBuilder.success(null, "No prior sessions"));
          }
          return ResponseEntity.ok(ResponseBuilder.success(restored.get(), "Session restored"));
      }

      // ──────────────────────────────────────────────────────────────────────
      // Helper
      // ──────────────────────────────────────────────────────────────────────

      /**
       * Extract the authenticated user's id from Spring Security context.
       * The principal is a {@link User} set by {@code AuthTokenFilter} via
       * {@code CustomAuthenticationToken}.
       */
      private Long currentUserId() {
          Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
          if (principal instanceof User user) {
              return user.getId();
          }
          throw new IllegalStateException("Unexpected principal type: " + principal.getClass());
      }
  }
  ```

  Verify: `./gradlew build` — compiles cleanly.

---

- [ ] 9. **Register chat-history routes in `GeneralHttpFilters`**.

  Add the new routes before the `.anyRequest().authenticated()` catch-all, following the existing
  pattern for AI admin routes. All chat-history routes require only `.authenticated()` (no special
  policy) — this matches the design intent that every logged-in user can access their own history,
  with ownership enforced at the service layer.

  File to modify:
  `src/main/java/co/ke/emtechhousee/emtr/Auth/Config/Http/HttpMvcMatchers/GeneralHttpFilters.java`

  Add the following block immediately before the `.anyRequest().authenticated()` line:
  ```java
  // AI Chat History — authenticated users access only their own sessions (ownership enforced at service layer)
  .requestMatchers(HttpMethod.GET,    "/api/v1/ai/chat-history").authenticated()
  .requestMatchers(HttpMethod.GET,    "/api/v1/ai/chat-history/restore").authenticated()
  .requestMatchers(HttpMethod.POST,   "/api/v1/ai/chat-history/logout-cleanup").authenticated()
  .requestMatchers(HttpMethod.GET,    "/api/v1/ai/chat-history/**").authenticated()
  .requestMatchers(HttpMethod.PATCH,  "/api/v1/ai/chat-history/**").authenticated()
  .requestMatchers(HttpMethod.DELETE, "/api/v1/ai/chat-history/**").authenticated()
  ```

  > Note: Spring Security evaluates `authorizeHttpRequests` rules in declaration order.
  > The more specific paths (`/restore`, `/logout-cleanup`) are listed before the wildcard `/**`
  > so they don't accidentally match a policy rule added later.
  > The `.authenticated()` shorthand is equivalent to `.access(new AuthenticatedAuthorizationManager())`.
  > In Spring Security 6 with the lambda DSL, use `.authenticated()` directly on the
  > `requestMatchers(...)` chain — no `access(...)` call needed.

  Verify: `./gradlew build` — compiles cleanly.

---

- [ ] 10. **Final build and test run**.

  Run the full test suite to confirm nothing is broken.

  Verify:
  ```bash
  cd /home/kennyweche/DevApps/Springboot/fam-recon-master-backend
  ./gradlew test
  ```
  Expected: all existing tests pass. The build must produce `BUILD SUCCESSFUL`.

  Also do a spot-check compile of the full application:
  ```bash
  ./gradlew build -x test
  ```

---

## File manifest (new files and modified files)

| # | Action   | File |
|---|----------|------|
| 1 | CREATE   | `src/main/resources/db-migration-ai-chat-history.sql` |
| 2 | MODIFY   | `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ConversationTurn.java` |
| 3 | MODIFY   | `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ConversationTurnRepository.java` |
| 4 | CREATE   | `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ChatSession.java` |
| 5 | CREATE   | `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ChatSessionRepository.java` |
| 6 | MODIFY   | `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ConversationStore.java` |
| 7 | CREATE   | `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ChatSessionService.java` |
| 8 | MODIFY   | `src/main/java/co/ke/emtechhousee/emtr/ai/rag/handler/AiChatHandler.java` |
| 9 | CREATE   | `src/main/java/co/ke/emtechhousee/emtr/ai/rag/conversation/ChatHistoryController.java` |
| 10 | MODIFY  | `src/main/java/co/ke/emtechhousee/emtr/Auth/Config/Http/HttpMvcMatchers/GeneralHttpFilters.java` |

## What is NOT changed (preserved exactly)

- `ConversationStore.append()` — signature and body unchanged.
- `ConversationCompactionService` — unchanged.
- All other AI pipeline classes (`RagService`, `PlanningService`, `ConversationExecutionService`, etc.) — unchanged.
- Existing DB tables `ai_conversation_turn`, `ai_conversation_exec_state` — no columns removed, only one column added.
- Existing test files — no modifications.
