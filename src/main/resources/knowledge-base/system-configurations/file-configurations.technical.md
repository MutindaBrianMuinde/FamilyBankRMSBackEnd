---
module: System Configurations
feature: File Configurations
doc_type: technical
doc_id: file-configurations-technical
version: 1
last_updated: 2026-08-12
---

# File Configurations — Technical Documentation

> Backend module: `co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs`  
> Base URL: `/api/v1/file-configs`

## Overview {#overview}

`FileConfig` defines one expected input file per GL account per reconciliation run. It is mandatory child data for the reconciliation engine: the engine resolves which files to read by querying `FileConfig` records for the active GL accounts in a module. Each `FileConfig` has a mandatory `@ManyToOne` link to `GlMaintenance` and an optional `@ManyToOne` link to `ModuleSession`. Session is required when the parent `ModuleType.hasSessions = true`. The `multipleBalances` field is constrained by the module's combined-file flags. Deletion is a **hard delete** — the row is removed from the database despite a `deletedBy` column existing on the entity; all repository queries filter by `deletedBy IS NULL`.

---

## Data Model — FileConfig {#data-model}

**Entity:** `FileConfig`  
**Table:** `file_config`



| Column | Java type | JPA / Constraint | Notes |
|---|---|---|---|
| `id` | `Long` | `@Id`, `@GeneratedValue(IDENTITY)` | PK |
| `gl_maintenance_id` | `Long` (FK) | `@ManyToOne(LAZY)`, `@JoinColumn(nullable=false)` | Parent GL account; required |
| `session_id` | `Long` (FK) | `@ManyToOne(EAGER)`, `@JoinColumn` | Module session; nullable; EAGER loaded |
| `fileType` | `FileType` enum | `@Enumerated(STRING)`, `@Column(nullable=false)` | `VARCHAR(50)` |
| `sourceType` | `SourceType` enum | `@Enumerated(STRING)`, `@Column(nullable=false)` | `VARCHAR(150)` |
| `fileName` | `String` | `@Column(nullable=false)` | Display / matching name |
| `fileHasDate` | `Boolean` | `@Column(nullable=false)` | Default `true` |
| `fileDateFormat` | `String` | `@Column` | `VARCHAR(100)`; conditional on `fileHasDate` |
| `fileExtension` | `String` | `@Column(nullable=false)` | `VARCHAR(10)` |
| `multipleBalances` | `Boolean` | `@Column(nullable=false)` | Default `false` |
| `status` | `Boolean` | `@Column(nullable=false)` | Default `true` |
| `createdAt` | `LocalDateTime` | `@CreationTimestamp`, `@Column(nullable=false, updatable=false)` | Auto-set |
| `updatedAt` | `LocalDateTime` | `@UpdateTimestamp` | Auto-set |
| `createdBy` | `String` | `@Column(nullable=false)` | User who created |
| `updatedBy` | `String` | `@Column` | User who last updated |
| `deletedBy` | `String` | `@Column` | Set if logically deleted (field exists; hard delete currently used) |

---

## Enums {#enums}

**FileType** (nested in entity package):

| Value | Description |
|---|---|
| `CORE` | Core banking file |
| `THIRDPARTY` | Third-party external file |
| `BRIDGE` | Bridge/linking file |
| `SETTLEMENT` | Settlement file |
| `CHARGES` | Charges file |
| `COMMISSIONS` | Commission entries file |
| `FLOAT` | Float balance file |

**SourceType** (`co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType`):

| Value |
|---|
| `SOURCE` |
| `DESTINATION` |
| `BRIDGE` |
| `SETTLEMENT` |
| `COMMISSION` |
| `SUMMARY` |
| `SWEEPING_SUMMARY` |
| `REVENUE_COLLECTION` |
| `CUSTOM_REPORT` |
| `TAX_CODES` |
| `PRN_BREAKDOWN` |
| `OTHER` |

---

## Request / Response DTO {#dto}

**Class:** `FileConfigDTO`

| Field | Type | Validation | Direction |
|---|---|---|---|
| `id` | `Long` | — | Response only |
| `glMaintenanceId` | `Long` | `@NotNull` | Request + Response |
| `glMaintenanceName` | `String` | — | Response only (populated from entity) |
| `glMaintenanceNumber` | `String` | — | Response only |
| `fileType` | `FileType` | `@NotNull` | Request + Response |
| `sourceType` | `SourceType` | `@NotNull` | Request + Response |
| `fileName` | `String` | `@NotBlank` | Request + Response |
| `fileExtension` | `String` | `@NotNull` | Request + Response |
| `fileDateFormat` | `String` | — | Conditional: required when `fileHasDate = true` |
| `fileHasDate` | `Boolean` | — | Request + Response |
| `multipleBalances` | `Boolean` | — | Request + Response |
| `status` | `Boolean` | — | Request (edit) + Response |
| `sessionId` | `Long` | — | Conditional: required when module has sessions |
| `sessionName` | `String` | — | Response only |

---

## POST `/api/v1/file-configs` — Create {#create}

**Request body:** `FileConfigDTO` (JSON, `@Valid`)

**Success response:** `201 Created` — `FileConfigDTO`

**Business logic:**
1. Validates `glMaintenanceId` resolves to a non-deleted GL account (`deletedBy IS NULL`); throws `ResourceNotFoundException` if missing.
2. Reads `ModuleType` from the resolved `GlMaintenance`.
3. **Session handling:**
   - If `ModuleType.hasSessions = true`: `sessionId` is required; validates session exists and belongs to this module's `ModuleType`; throws `ResourceNotFoundException` / `ResourceValidationException` otherwise.
   - If `ModuleType.hasSessions = false`: `sessionId` must be `null`; throws if provided.
4. **Multiple-balances validation** (when `multipleBalances = true`):
   - `sourceType = SOURCE` → `ModuleType.isCoreCombinedFiles` must be `true`.
   - `sourceType = DESTINATION` → `ModuleType.isThirdPartyCombinedFiles` must be `true`.
   - Any other `sourceType` → throws `ResourceValidationException("Unapplicable")`.
5. Sets `createdBy` from authenticated principal.
6. Saves entity.
7. Logs audit: resource `"File Configs"`, event `CREATE`, status `SUCCESS`, details `FileConfigDTO`.

**Error responses:**

| Condition | HTTP status |
|---|---|
| GL not found or deleted | 404 `ResourceNotFoundException` |
| Session required but missing | 400 `ResourceValidationException` |
| Session not found or wrong module | 404 / 400 |
| `multipleBalances = true` on unsupported source type | 400 `ResourceValidationException` |
| `multipleBalances = true` but module flag not set | 400 `ResourceValidationException` |
| `@Valid` constraint failure | 400 |

---

## PUT `/api/v1/file-configs/{id}` — Update {#update}
changed
**Path param:** `id` (Long)  
**Request body:** `FileConfigDTO` (JSON, `@Valid`)

**Success response:** `200 OK` — `FileConfigDTO`

**Business logic:**
1. Loads existing `FileConfig` via `findByIdAndNotDeleted(id)`; throws `ResourceNotFoundException` if missing.
2. If `glMaintenanceId` changed: validates and loads new GL; updates `glMaintenance` reference.
3. Re-evaluates session and multiple-balances validation against the (possibly new) `ModuleType`.
4. Updates all mutable fields.
5. Sets `updatedBy` from authenticated principal.
6. Saves entity.
7. Logs audit: event `UPDATE`, details `{id, updatedDTO}`.

---

## DELETE `/api/v1/file-configs/{id}` — Delete {#delete}


change
> This is a **hard delete** — the row is permanently removed from the database.

**Path param:** `id` (Long)

**Success response:** `204 No Content`

**Business logic:**
1. Loads entity (soft-delete-aware: `deletedBy IS NULL`); throws `ResourceNotFoundException` if missing.
2. Logs audit: event `DELETE`, status `SUCCESS`.
3. Calls `fileConfigRepository.delete(entity)` — physical row removal.

> Note: The entity has a `deletedBy` field, suggesting a future soft-delete migration. All existing repository queries already guard with `AND f.deletedBy IS NULL`. Until migrated, deletion is permanent.

---

## GET `/api/v1/file-configs` — Get all (paginated) {#get-all}

**Query parameters:**

| Param | Type | Default | Description |
|---|---|---|---|
| `page` | int | `0` | Zero-based page index |
| `size` | int | `10` | Page size |
| `sortBy` | String | `"id"` | Sort field |
| `direction` | String | `"desc"` | `"asc"` or `"desc"` |

**Success response:** `200 OK`
```json
{
  "result": {
    "data": [ /* FileConfigDTO[] */ ],
    "currentPage": 0,
    "totalElements": 42,
    "totalPages": 5
  },
  "message": "..."
}
```

---

## GET `/api/v1/file-configs/search` — Search {#search}

**Query parameters:**

| Param | Type | Required |
|---|---|---|
| `searchValue` | String | Yes |
| `page` | int | No (default `0`) |
| `size` | int | No (default `10`) |
| `sortBy` | String | No |
| `direction` | String | No |

**JPQL query** (multi-field, case-insensitive):
```sql
SELECT f FROM FileConfig f
LEFT JOIN f.glMaintenance g
LEFT JOIN g.moduleType m
WHERE f.deletedBy IS NULL
AND (
  LOWER(g.glName)                     LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(g.glNumber)                   LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(g.statementAccountNumber)     LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(m.moduleName)                 LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(f.fileName)                   LIKE LOWER(CONCAT('%', :keyword, '%'))
)
```

> Note: Search covers GL name, GL number, statement account number, module name, and file name. It does **not** search `fileType` or `sourceType` enum values.

Logs audit event `READ` on every search call.

---

## GET `/api/v1/file-configs/{id}` — Get by ID {#get-by-id}

**Path param:** `id` (Long)

**Success response:** `200 OK` — `FileConfigDTO`

**Repository call:** `findByIdAndNotDeleted(id)` — `LEFT JOIN FETCH f.glMaintenance WHERE f.id = :id AND f.deletedBy IS NULL`

**Error response:** `404` via `ResourceNotFoundException` if not found or deleted.

---

## GET `/api/v1/file-configs/gl-maintenance/{glMaintenanceId}` — Get by GL {#get-by-gl}

Returns all File Configurations for a specific GL account.

**Path param:** `glMaintenanceId` (Long)

**Success response:** `200 OK` — `List<FileConfigDTO>`

**Repository call:** `findByGlMaintenanceId(glMaintenanceId)` — `WHERE f.glMaintenance.id = :id AND f.deletedBy IS NULL`

---

## GET `/api/v1/file-configs/module-type/{moduleTypeId}` — Get by Module Type {#get-by-module}

Returns all File Configurations across all GL accounts of a Module Type.

**Path param:** `moduleTypeId` (Long)

**Success response:** `200 OK` — `List<FileConfigDTO>`

**Repository call:** `findByModuleTypeId(moduleTypeId)` — `WHERE f.glMaintenance.moduleType.id = :moduleTypeId AND f.deletedBy IS NULL`

---

## GET `/api/v1/file-configs/template` — Download bulk-import template {#template}

Returns an Excel file with the expected columns for bulk import.

**Success response:** Binary `Blob` (Excel file download)

---

## POST `/api/v1/file-configs/bulk-upload` — Bulk import {#bulk-upload}

**Request body:** `multipart/form-data` with file field (`.xls` or `.xlsx`)

**Success response:** `200 OK` — summary message with created count and failure count.

---

## Repository queries {#repository}

**Interface:** `FileConfigRepository extends JpaRepository<FileConfig, Long>`

All custom queries include `AND f.deletedBy IS NULL` to honour the soft-delete marker.

| Method | Used by |
|---|---|
| `findByIdAndNotDeleted(Long)` | getById, update, delete — eager-loads GL |
| `findByGlMaintenanceId(Long)` | Get all configs for a GL |
| `findByModuleTypeId(Long)` | Get all configs for a module |
| `findAllActive()` | Batch operations — `LEFT JOIN FETCH f.glMaintenance` |
| `findByFileType(FileType)` | Filter by file type |
| `findByStatus(Boolean)` | Filter active/inactive |
| `search(String keyword, Pageable)` | 5-field search with pagination |
| `findByGlMaintenanceIdAndFileType(Long, FileType)` | GL + file type lookup |
| `findAllByGlMaintenanceIdAndSourceType(Long, SourceType)` | GL + source type list |
| `findByGlMaintenanceIdAndSourceType(Long, SourceType)` | Single result GL + source type |
| `findAllByGlMaintenanceIdAndFileType(Long, SourceType)` | GL + source type (multiple) |
| `findFirstGlMaintenanceIdBySourceType(Set<Long>, SourceType)` | First GL with non-empty fileName for source |
| `findDistinctByFileNameAmongMatching(Set<Long>, FileType, SourceType)` | Distinct file names by type + source |
| `findAllByGlMaintenanceIdAndSourceTypeAndSession_IdAndStatus(...)` | Session-aware multi-param filtering |
| `findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatus(...)` | Non-session multi-param filtering |
| `existsByFileNameAndFileTypeAndSession(...)` | Uniqueness check with session |
| `existsByFileNameAndFileTypeAndIdNot(...)` | Update-safe uniqueness (excludes current ID) |
| `existsByFileNameAndFileTypeAndSessionIsNull(...)` | Uniqueness check for sessionless modules |
| `findByFileConfigIdAndGlMaintenanceIdAndFileType(Long, Long, SourceType)` | Complex 3-param lookup |

---

## Audit logging {#audit}

All mutating operations call `AuditTrailProvider.log(...)` with:
- **Resource:** `"File Configs"`
- **Event type:** `CREATE`, `READ` (search), `UPDATE`, or `DELETE`
- **Status:** `SUCCESS`
- **Changes map:** full DTO on create/update; ID on delete; keyword on search.
- **Actor:** `"Created By " + userService.getFullNameOrEmail()`

---

## Frontend service calls {#frontend}

**Angular service:** `ConfigshandlerService`  
**Base URL field:** `filesconfigs_url = environment.apiUrl + "/api/v1/file-configs"`

| Service method | HTTP call |
|---|---|
| `getAllFileConfigurations(page, size, sortBy, direction)` | `GET /api/v1/file-configs?page=&size=&sortBy=&direction=` |
| `getAllFileConfigurationsForDropdown()` | `GET /api/v1/file-configs?page=0&size=10000` |
| `searchFileConfigurations(params)` | `GET /api/v1/file-configs/search?searchValue=&...` |
| `getFileConfigurationById(id)` | `GET /api/v1/file-configs/{id}` |
| `getFileConfigurationByGlId(glMaintenanceId)` | `GET /api/v1/file-configs/gl-maintenance/{id}` |
| `createFileConfiguration(data)` | `POST /api/v1/file-configs` |
| `updateFileConfiguration(id, data)` | `PUT /api/v1/file-configs/{id}` |
| `deleteFileConfiguration(id)` | `DELETE /api/v1/file-configs/{id}` |
| `downloadFileConfigurationTemplate()` | `GET /api/v1/file-configs/template` |
| `uploadFileConfigurationsBulk(formData)` | `POST /api/v1/file-configs/bulk-upload` |

A legacy `FileConfigService` (`/api/v1/recon-file-config/*`) also exists in `data/services/` but is deprecated. Active components use `ConfigshandlerService`.

---

## Known edge cases {#edge-cases}

1. **Hard delete despite `deletedBy` field:** `DELETE /api/v1/file-configs/{id}` physically removes the row. The `deletedBy` column exists and repository queries guard with `deletedBy IS NULL`, indicating a soft-delete migration is anticipated but not yet activated. Until then, deletions are irreversible.

2. **Duplicate check commented out on create:** The service contains a uniqueness check by `(fileName, fileType, session)` that is currently commented out. This means duplicate file configurations (same name, type, and session on the same GL) can be created without error.

3. **Search does not cover `fileType` or `sourceType`:** The 5-field JPQL search covers GL name, GL number, statement account, module name, and file name only. Searching for "CORE" or "SOURCE" returns no results via the search endpoint.

4. **`multipleBalances` validation is module-flag dependent:** Setting `multipleBalances = true` on a SOURCE file requires `ModuleType.isCoreCombinedFiles = true`; on a DESTINATION file requires `ModuleType.isThirdPartyCombinedFiles = true`. On any other source type it is rejected outright. This validation runs on both create and update.

5. **Session is EAGER-loaded:** `ModuleSession` is fetched with `FetchType.EAGER` on `FileConfig`. For modules with sessions, every `FileConfig` query joins the `module_sessions` table even when the session data is not needed.

6. **APPROVE/REJECT permissions exist but no workflow:** The permissions `APPROVE_FILE_CONFIGURATION` and `REJECT_FILE_CONFIGURATION` are defined in the Angular permissions reference and in the sidebar guard. No approval workflow is implemented in the backend — File Configurations go directly to active status on creation. These permissions are placeholders for a future maker-checker implementation.

7. **Legacy service coexists:** `FileConfigService` in `data/services/` points to `/api/v1/recon-file-config/*` (a deprecated base path). Active components use `ConfigshandlerService` with `/api/v1/file-configs`. Calls to the old base path should be treated as dead code.

8. **`getAllFileConfigurationsForDropdown` fetches up to 10,000 records:** The dropdown variant uses `size=10000`. On systems with large numbers of file configurations this can produce very large payloads; consider a search-as-you-type endpoint for downstream consumers.
