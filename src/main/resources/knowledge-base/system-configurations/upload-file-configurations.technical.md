---
module: System Configurations
feature: Upload File Configurations
doc_type: technical
doc_id: upload-file-configurations-technical
version: 1
last_updated: 2026-08-12
---

# Upload File Configurations — Technical Reference

> System Configurations > GL Configs > Upload File Configurations

## Entity model — FileConfig {#entity}

**Table:** `file_config`

| Field | Java type | Column | Constraints | Notes |
|---|---|---|---|---|
| `id` | `Long` | `id` | PK, auto-increment | — |
| `glMaintenance` | `GlMaintenance` | `gl_maintenance_id` | FK NOT NULL (fk_file_config_gl_maintenance), LAZY | ManyToOne |
| `session` | `ModuleSession` | `session_id` | FK nullable (fk_file_config_session), EAGER | ManyToOne; null for non-session modules |
| `fileType` | `FileType` (enum) | `file_type` | NOT NULL, length 50 | Stored as STRING |
| `sourceType` | `SourceType` (enum) | `source_type` | NOT NULL, VARCHAR(150) | Separate enum class |
| `fileName` | `String` | `file_name` | NOT NULL | — |
| `fileHasDate` | `Boolean` | `file_has_date` | NOT NULL, default true | — |
| `fileDateFormat` | `String` | `file_date_format` | nullable, length 100 | — |
| `fileExtension` | `String` | `file_extension` | NOT NULL, length 10 | — |
| `multipleBalances` | `Boolean` | `multiple_balances` | NOT NULL, default false | — |
| `status` | `Boolean` | `status` | default true | — |
| `createdAt` | `LocalDateTime` | `created_at` | NOT NULL, not updatable | `@CreationTimestamp` |
| `updatedAt` | `LocalDateTime` | `updated_at` | nullable | `@UpdateTimestamp` |
| `createdBy` | `String` | `created_by` | NOT NULL | Set from UserService |
| `updatedBy` | `String` | `updated_by` | nullable | Set from UserService on update |
| `deletedBy` | `String` | `deleted_by` | nullable | Soft-delete marker field; see edge cases |

No `@SQLDelete` or `@Where` Hibernate annotations — the `deletedBy` field is present but the entity does not implement a true soft-delete at the ORM level. Repository queries manually filter `deletedBy IS NULL`.

---

## Enums {#enums}

### FileType (inner enum in FileConfig)

| Value | Meaning |
|---|---|
| `CORE` | Core bank file |
| `THIRDPARTY` | Third-party file (Angular label: THIRD_PARTY) |
| `BRIDGE` | Bridge / intermediary file |
| `SETTLEMENT` | Settlement file |
| `CHARGES` | Charges file |
| `COMMISSIONS` | Commissions file |
| `FLOAT` | Float file |

### SourceType (class: `co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType`)

| Value | Meaning |
|---|---|
| `SOURCE` | Core / originating side |
| `DESTINATION` | Third-party / receiving side |
| `BRIDGE` | Intermediary file |
| `OTHER` | Unclassified |
| `SETTLEMENT` | Settlement side |
| `COMMISSION` | Commission/fee file |
| `SUMMARY` | Summary-level file |
| `SWEEPING_SUMMARY` | Sweep summary |
| `REVENUE_COLLECTION` | Revenue collection |
| `CUSTOM_REPORT` | Custom report |
| `TAX_CODES` | Tax codes reference |
| `PRN_BREAKDOWN` | Payment reference number breakdown |

---

## DTO — FileConfigDTO {#dto}

| Field | Type | Validation | Direction | Notes |
|---|---|---|---|---|
| `id` | `Long` | — | Response | Null on create |
| `glMaintenanceId` | `Long` | `@NotNull` | Request + Response | — |
| `glMaintenanceName` | `String` | — | Response only | Derived from GlMaintenance |
| `glMaintenanceNumber` | `String` | — | Response only | Derived from GlMaintenance |
| `fileType` | `FileType` | `@NotNull` | Request + Response | — |
| `sourceType` | `SourceType` | `@NotNull` | Request + Response | — |
| `fileName` | `String` | `@NotBlank` | Request + Response | — |
| `fileExtension` | `String` | `@NotNull` | Request + Response | — |
| `fileDateFormat` | `String` | — | Request + Response | Required conditionally in service |
| `fileHasDate` | `Boolean` | — | Request + Response | — |
| `multipleBalances` | `Boolean` | — | Request + Response | — |
| `status` | `Boolean` | — | Request + Response | — |
| `sessionId` | `Long` | — | Request + Response | Null for non-session modules |
| `sessionName` | `String` | — | Response only | Derived from ModuleSession |

---

## REST endpoints {#endpoints}

Base path: `/api/v1/file-configs`

### POST /api/v1/file-configs — Create file configuration {#create}

**Request body:** `FileConfigDTO` (`@Valid`)

**Service logic:**
1. Loads `GlMaintenance`; throws `ResourceNotFoundException` if absent or `deletedBy` is not null.
2. Derives `ModuleType` from the GL.
3. Calls `validateMultipleBalances(dto, moduleType)` — see validation section.
4. Session handling: if `moduleType.hasSessions = true`, `sessionId` is required and the session must belong to the same module type. If `hasSessions = false`, `sessionId` must be null.
5. Duplicate check: `existsByFileNameAndFileTypeAndSession` (or `existsByFileNameAndFileTypeAndSessionIsNull`) — **currently commented out**; duplicates are allowed on create.
6. Builds entity, sets `createdBy`, saves.
7. Logs `AuditEventType.CREATE`.

**Response:** `201 Created` with `FileConfigDTO`.

---

### GET /api/v1/file-configs/{id} — Get by ID {#get-by-id}

Uses `findByIdAndNotDeleted` (filters `deletedBy IS NULL`).

**Response:** `200 OK` with `FileConfigDTO`.

**Error:** `ResourceNotFoundException` if not found or soft-deleted.

---

### GET /api/v1/file-configs — Get all (paginated) {#get-all}

**Query params:** `page` (default 0), `size` (default 10), `sortBy` (default `id`), `direction` (default `asc`).

Calls `findAll(pageable)` — does NOT filter by `deletedBy`. All records including soft-deleted ones are returned.

**Response:** `200 OK` with `ApiResponse<PagedResponse<FileConfigDTO>>`.

---

### GET /api/v1/file-configs/search — Search (paginated) {#search}

**Query params:** `searchValue` (required), `page`, `size`, `sortBy`, `direction`.

Search fields (case-insensitive LIKE): `glMaintenance.glName`, `glMaintenance.glNumber`, `glMaintenance.statementAccountNumber`, `glMaintenance.moduleType.moduleName`, `fileName`. Filters `deletedBy IS NULL`.

Logs `AuditEventType.READ`.

**Response:** `200 OK` with `ApiResponse<PagedResponse<FileConfigDTO>>`.

---

### GET /api/v1/file-configs/gl-maintenance/{glMaintenanceId} — Get by GL {#get-by-gl}

Validates GL exists. Returns all file configs for that GL (filters `deletedBy IS NULL`).

**Response:** `200 OK` with `List<FileConfigDTO>`.

---

### GET /api/v1/file-configs/module-type/{moduleTypeId} — Get by module type {#get-by-module}

Returns all file configs whose GL's module type matches.

**Response:** `200 OK` with `List<FileConfigDTO>`.

---

### PUT /api/v1/file-configs/{id} — Update file configuration {#update}

**Request body:** `FileConfigDTO` (`@Valid`)

**Service logic:**
1. Loads existing via `findByIdAndNotDeleted`.
2. If `glMaintenanceId` changed: loads new GL, validates not deleted, updates reference.
3. Validates multipleBalances.
4. Session handling (same rules as create).
5. Duplicate check (enforced, unlike create): throws `DuplicateResourceException` if another record has same `fileName` + `fileType` + `session`.
6. Updates all mutable fields; sets `updatedBy`.
7. Logs `AuditEventType.UPDATE`.

**Response:** `200 OK` with updated `FileConfigDTO`.

---

### DELETE /api/v1/file-configs/{id} — Delete file configuration {#delete}

Loads via `findByIdAndNotDeleted`, then calls `fileConfigRepository.delete(fileConfig)` — hard delete.

Logs `AuditEventType.DELETE`.

**Response:** `204 No Content`.

---

## Multiple balances validation {#multiple-balances}

Method: `validateMultipleBalances(FileConfigDTO dto, ModuleType moduleType)`

| Condition | Result |
|---|---|
| `multipleBalances = false` | Always passes — no check |
| `multipleBalances = true` AND `sourceType = SOURCE` AND `moduleType.isCoreCombinedFiles = true` | Passes |
| `multipleBalances = true` AND `sourceType = DESTINATION` AND `moduleType.isThirdPartyCombinedFiles = true` | Passes |
| Any other combination with `multipleBalances = true` | `ResourceValidationException("Unapplicable!!!")` |

---

## Session logic {#session-logic}

| `moduleType.hasSessions` | `dto.sessionId` | Result |
|---|---|---|
| `true` | null | `ResourceValidationException("Session is required for this module")` |
| `true` | provided | Loads session; validates `session.moduleType.id == moduleType.id` |
| `false` | null | Passes |
| `false` | provided | `ResourceValidationException("This module does not support sessions")` |

---

## Repository — FileConfigRepository {#repository}

```
extends JpaRepository<FileConfig, Long>
```

| Method | Query type | Notes |
|---|---|---|
| `findByGlMaintenanceId(Long)` | Custom JPQL | Filters `deletedBy IS NULL` |
| `findByModuleTypeId(Long)` | Custom JPQL | Via GL → moduleType join; filters `deletedBy IS NULL` |
| `findByFileType(FileType)` | Custom JPQL | Filters `deletedBy IS NULL` |
| `findByStatus(Boolean)` | Custom JPQL | Filters `deletedBy IS NULL` |
| `findAllActive()` | Custom JPQL | LEFT JOIN FETCH glMaintenance; `deletedBy IS NULL` |
| `findByIdAndNotDeleted(Long)` | Custom JPQL | LEFT JOIN FETCH glMaintenance; `deletedBy IS NULL` |
| `search(String keyword, Pageable)` | Custom JPQL | 5-field LIKE search; `deletedBy IS NULL`; paginated |
| `findByGlMaintenanceIdAndFileType(Long, FileType)` | Custom JPQL | Single record; does NOT filter deletedBy |
| `findByFileConfigIdAndGlMaintenanceIdAndFileType(Long, Long, SourceType)` | Custom JPQL | Filters `deletedBy IS NULL` |
| `findAllByGlMaintenanceIdAndFileType(Long, SourceType)` | Custom JPQL | Filters `deletedBy IS NULL` |
| `findFirstGlMaintenanceIdBySourceType(Set<Long>, SourceType)` | Custom JPQL | Returns first GL id; non-empty fileName |
| `findDistinctByFileNameAmongMatching(Set<Long>, FileType, SourceType)` | Custom JPQL | Subquery MIN(id) GROUP BY fileName |
| `findByGlMaintenanceIdAndSourceType(Long, SourceType)` | Derived | — |
| `findAllByGlMaintenanceIdAndSourceType(Long, SourceType)` | Derived | — |
| `existsByFileNameAndFileTypeAndSession(String, FileType, ModuleSession)` | Derived | Used in create duplicate check (commented out) |
| `existsByFileNameAndFileTypeAndIdNot(String, FileType, Long)` | Derived | — |
| `existsByFileNameAndFileTypeAndSessionAndIdNot(String, FileType, ModuleSession, Long)` | Derived | Used in update duplicate check (enforced) |
| `existsByFileNameAndFileTypeAndSessionIsNullAndIdNot(String, FileType, Long)` | Derived | Used in update duplicate check for null-session modules |
| `existsByFileNameAndFileTypeAndSessionIsNull(String, FileType)` | Derived | Used in create duplicate check (commented out) |
| `findAllByGlMaintenanceIdAndSourceTypeAndSession_IdAndStatus(...)` | Derived | Ordered variants also present |
| `findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatus(...)` | Derived | Ordered variants also present |

---

## Audit logging {#audit}

| Event | AuditEventType | AuditEventStatus | Entity name |
|---|---|---|---|
| Create | CREATE | SUCCESS | "File Configs" |
| Search | READ | SUCCESS | "File Configs " (trailing space) |
| Update | UPDATE | SUCCESS | "File Configs" |
| Delete | DELETE | SUCCESS | "File Configs " (trailing space) |

Note: GET by ID and GET all do not log audit events.

---

## Bulk upload endpoints {#bulk-upload}

The Angular service calls:
- `GET /api/v1/file-configs/template` — downloads an Excel template (blob)
- `POST /api/v1/file-configs/bulk-upload` — uploads filled template (multipart/form-data)

These endpoints are referenced in the Angular service but are **not present in `FileConfigController`**. They may be handled in a separate controller or may not yet be implemented on the backend.

---

## Edge cases {#edge-cases}

1. **Soft-delete field without soft-delete ORM** — `deletedBy` field exists and some repository queries filter `deletedBy IS NULL`, but the entity has no `@SQLDelete`/`@Where` annotations. `fileConfigRepository.delete()` issues a real SQL DELETE, not an UPDATE. Records are physically removed; the `deletedBy` field never gets populated through normal service flows.

2. **GET all does not filter deletedBy** — `getAllFileConfigs` calls `findAll(pageable)` without any `deletedBy IS NULL` filter. If any record somehow gets `deletedBy` set without deletion, it would still appear in the list.

3. **Create duplicate check commented out** — `existsByFileNameAndFileTypeAndSession` check is present but commented out in `create`. Duplicate file configs (same fileName + fileType + session) are currently allowed on creation but blocked on update.

4. **Session validation asymmetry** — session is validated against module type on both create and update. However, GL can be changed on update and the session is then validated against the new GL's module type, which may silently accept a previously-invalid session.

5. **Angular GL filter** — the GL dropdown only shows records where `approvalStatus === 'APPROVED' && status === true`. If a GL becomes unapproved or inactive after a file config is created, that file config still exists but the GL cannot be selected in the form again.

6. **`multipleBalances` validation "Unapplicable!!!" message** — the thrown error message has three exclamation marks and an inconsistent spelling in the else-branch (`"Unapplicable"` without `!!!`). Both throw `ResourceValidationException`.

7. **FileType enum name mismatch** — backend uses `THIRDPARTY` (no underscore); Angular form enum uses `THIRD_PARTY`. The Angular value is sent as `THIRDPARTY` after mapping but callers must be aware of this discrepancy.

8. **`session` is EAGER** — `ModuleSession` is loaded eagerly on every `FileConfig` fetch, even when session information is not needed.

9. **Search logs audit READ** — every search call produces an audit trail entry. High-frequency searches from the live list will generate significant audit volume.

10. **Bulk upload backend gap** — `GET /api/v1/file-configs/template` and `POST /api/v1/file-configs/bulk-upload` are called by the Angular service but not declared in `FileConfigController`. The bulk upload UI flow may fail at runtime unless these endpoints are implemented in another controller.
