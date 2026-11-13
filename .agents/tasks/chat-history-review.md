# AI Chat History — Persistent Sessions for the Reconciliation Assistant

This change adds durable per-user chat history to the existing AI pipeline: a `ChatSession` index table, turn-level `userId` attribution, a REST controller for history CRUD, and wire-up inside `AiChatHandler` to register and touch sessions on every turn. It is a second-pass review; the first pass raised three findings (assistant turns missing userId, `getSession()` ownership ordering, missing `restore-latest` endpoint) all of which are fixed here and confirmed by a clean `BUILD SUCCESSFUL` from Gradle.

Watch for: **confirmed** — `deleteSession` hard-deletes `ConversationTurn` rows on session delete despite the design intent to retain them for audit. **possible** — `bulkDeleteUserSessions` is non-atomic inside a single `@Transactional` and re-entrant (each per-session call opens its own transaction via `deleteSession`). **confirmed** — `renameSession` does not check `deletedAt`, so a soft-deleted session's title can be patched back.

**Verdict**: NEEDS_CHANGES

---

## High-level view

Context isolation is structurally sound. `requireOwner` is called on every read and write path before any data is returned or mutated, and the ownership-before-deletedAt ordering fixed in this iteration closes the information-leak vector where a non-owner could distinguish a deleted session from a nonexistent one via 403 vs. 404.

The existing `ConversationStore.append(String, String, String)` three-arg overload is untouched. `appendWithUser` is a new parallel method. `CompactionService.maybeCompact` and `replaceOlderWithSummary` are unmodified. The backward-compatible no-arg `appendAssistantTurn(conversationId, content)` shim in `AiChatHandler` correctly delegates to the three-arg form. No pre-existing call site was broken.

There is a behavioural gap in `deleteSession`: the method calls `conversationStore.clear(conversationId)` which executes `repo.deleteByConversationId(...)` — a hard delete of all `ConversationTurn` rows — immediately on soft-delete. The comment on `deleteSession` says "underlying ConversationTurn rows are NOT deleted — they remain for audit." The code contradicts this comment. Every call to `deleteSession` (both direct and via `bulkDeleteUserSessions`) wipes the durable turn history.

The `bulkDeleteUserSessions` method is marked `@Transactional` but each inner call to `deleteSession` opens its own transaction (also `@Transactional`). The outer transaction has no meaningful atomicity guarantee across the loop — a failure after three deletes will have already committed those three. The exception is caught and logged, so this is a best-effort operation by design, but the `@Transactional` annotation on the outer method is misleading and may cause unexpected behaviour if the caller expects rollback-or-all semantics.

`renameSession` does not guard against renaming a soft-deleted session. `requireSession` returns any session regardless of `deletedAt`, so `PATCH /{conversationId}/title` succeeds on a deleted session. Calling `GET /{conversationId}/meta` immediately after returns 404 — the session is renamed but invisible through the read API.

The API surface matches the endpoint count and verbs specified. All seven endpoints are present (including `restore-latest` added in this iteration), ownership is enforced, and 403/404 status codes are consistent. One gap: `getTurns`, `renameSession`, `deleteSession`, and `restoreSessionContext` let `EntityNotFoundException` from `requireSession` propagate uncaught, producing a 500 for an unknown `conversationId` unless the application has a global `@ControllerAdvice` mapping this exception to 404.

The security filter registers all five chat-history URL patterns before `.anyRequest().authenticated()`, so the routes are protected. The wildcard `GET /api/v1/ai/chat-history/**` correctly covers the new `/restore-latest` path.

---

<details>
<summary>Issues (4)</summary>

1. **Turn history wiped on delete** — `deleteSession` calls `conversationStore.clear()` which hard-deletes all `ConversationTurn` rows. The method Javadoc says turns are retained for audit. Either remove the `clear()` call from `deleteSession` and evict only the in-memory cache entry, or update the Javadoc to match — but hard-delete on soft-delete is data loss. Affects both single-session delete and logout bulk-delete.

2. **`renameSession` accepts soft-deleted sessions** — `requireSession` does not filter by `deletedAt`, so a PATCH to a deleted session's title succeeds silently, leaving an inconsistent state (renamed but unreachable via GET). Add a `deletedAt == null` guard in `requireSession` or in `renameSession` itself.

3. **`bulkDeleteUserSessions` outer `@Transactional` is misleading** — The exception handler inside the loop swallows failures, so a mid-loop failure silently commits partial deletions without rollback. Remove the `@Transactional` annotation if best-effort-per-session is the intent.

4. **`EntityNotFoundException` propagates as 500 from turn-history endpoints** — `getTurns`, `renameSession`, `deleteSession`, and `restoreSessionContext` do not catch `EntityNotFoundException` from `requireSession`. An unknown `conversationId` produces a 500 unless a global `@ControllerAdvice` maps this exception to 404. Add either a handler or a catch block in the controller.

</details>

<details>
<summary>Details</summary>

## Context isolation across all six ownership enforcement sites

`requireSession` does not filter by `deletedAt`. For `restoreSessionContext` this is acceptable — an owner recovering turns from a deleted session before the hard-purge job runs is reasonable. For `renameSession` it is not: a PATCH to a deleted session's title succeeds silently via `requireSession` → `requireOwner` → mutate, leaving a renamed row that `getSession` will never surface (returns `null` for deleted sessions). The inconsistency is confirmed — a deleted session's title can be changed without any error.

## deleteSession turn retention gap

`deleteSession` calls `conversationStore.clear(conversationId)`:

```java
// In ConversationStore.clear():
repo.deleteByConversationId(conversationId);  // ← hard delete, all ConversationTurn rows
cache.remove(conversationId);
```

The Javadoc on `deleteSession` says:
> "The underlying ConversationTurn rows are NOT deleted — they remain for audit."

These two are directly contradictory. At logout, `bulkDeleteUserSessions` iterates all active sessions and calls `deleteSession` on each, so logout destroys the entire turn history for the user. If the intent is soft-delete with deferred purge, `deleteSession` should only evict the cache entry (`cache.remove(conversationId)`) without calling the DB delete.

## `bulkDeleteUserSessions` transaction boundary

`bulkDeleteUserSessions` is `@Transactional` while its loop catches and swallows exceptions mid-iteration. A failure on the third session silently commits the first two deletions without rollback, because the exception handler prevents the transaction from propagating the failure outward. The `@Transactional` annotation signals atomicity to the reader but does not deliver it. Remove it if best-effort-per-session is the intent; alternatively propagate the exception and let the caller decide whether partial completion is acceptable.

## `EntityNotFoundException` propagates as 500 from turn-history endpoints

`getTurns`, `renameSession`, `deleteSession`, and `restoreSessionContext` all call `requireSession`, which throws `jakarta.persistence.EntityNotFoundException` for an unknown `conversationId`. None of the controller methods catch this exception — it propagates out and will produce a 500 unless the application has a global `@ControllerAdvice` mapping `EntityNotFoundException` to 404. If no such handler exists, callers get an ambiguous 500 instead of a clear 404.



</details>

---

<details>
<summary>File map</summary>

| File | What changed |
|------|-------------|
| `ConversationTurn.java` | Added nullable `userId` column |
| `ConversationTurnRepository.java` | Added `backfillUserId` JPQL update query |
| `ChatSession.java` | New entity — session index row with title, preview, turn count, soft-delete |
| `ChatSessionRepository.java` | New repository with user-scoped list, search, and conversationId lookup |
| `ChatSessionService.java` | New service — full session lifecycle, context restoration, ownership enforcement |
| `ConversationStore.java` | Added `appendWithUser` overload; all existing methods unchanged |
| `AiChatHandler.java` | Added `appendAssistantTurn` two-overload pattern; `userId` captured and threaded through all turn-append call sites; `registerOrTouch` and `updatePreviewIfAbsent` called per turn |
| `ChatHistoryController.java` | New REST controller — 7 endpoints (list, turns, meta, rename, delete, logout-cleanup, restore-latest) |
| `GeneralHttpFilters.java` | Added 5 chat-history route matchers before `anyRequest().authenticated()` |

Full diff: `git diff main -- src/main/java/co/ke/emtechhousee/emtr/ai/`

</details>
