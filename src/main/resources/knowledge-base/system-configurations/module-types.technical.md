---
module: System Configurations
feature: Module Types
doc_type: technical
doc_id: module-types-technical
version: 1
last_updated: 2026-08-12
---

# Module Types — Technical Documentation

> Backend module: `co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations`  
> Base URL: `/api/v1/module-type`  
> Export/Import URL: `/api/v1/module-export`

## Overview {#overview}

`ModuleType` is the central configuration entity in the domain. GL accounts (`GlMaintenance`), matching configurations, status classifications, and reconciliation runs all reference a `ModuleType` by ID. It carries 20+ boolean feature flags, an optional ordered sessions list, a `@ManyToOne` link to `Subsidiary`, and `@OneToMany` relationships to `GlMaintenance` and `ReconStatus`. Deletion is a soft delete (`status = false`); a separate hard-delete endpoint cascades removal of all children via the export/import controller.

---

## Data Model — ModuleType {#data-model}

**Entity:** `ModuleType`  
**Table:** `module_type`

| Column | Java type | Notes |
|---|---|---|
| `id` | `Long` | PK, IDENTITY |
| `moduleName` | `String` | Required; unique |
| `subsidiary_id` | `Long` (FK) | `@ManyToOne(LAZY)` → `Subsidiary`; `NOT NULL` |
| `processType` | `ProcessType` enum | `RECONCILIATION` or `SETTLEMENT`; `NOT NULL` |
| `reconType` | `ReconType` enum | See enum values below; `NOT NULL` |
| `status` | `Boolean` | Default `true`; set to `false` on soft delete |
| `isThirdPartyCombinedFiles` | `Boolean` | |
| `isCoreCombinedFiles` | `Boolean` | |
| `hasManyToManyMatching` | `Boolean` | |
| `hasManyToManyManualMatching` | `Boolean` | Default `false` |
| `byPassNormalMatching` | `Boolean` | |
| `glNumberMatchWithStatementAccount` | `Boolean` | |
| `hasVarianceCheck` | `Boolean` | Default `true` |
| `postVarianceCheck` | `Boolean` | |
| `hasSourceBalance` | `Boolean` | Default `true` |
| `hasDestBalance` | `Boolean` | Default `true` |
| `autoPosting` | `Boolean` | Default `false` |
| `postingFile` | `Boolean` | Default `false` |
| `hasBridgeFile` | `Boolean` | Default `false` |
| `openManualMatching` | `Boolean` | Default `false` |
| `skipBalanceCarryForward` | `Boolean` | Default `false` |
| `autoCleanDuplicates` | `Boolean` | Default `false` |
| `autoBalanceMatching` | `Boolean` | Default `false` |
| `creditAmortizationEnabled` | `Boolean` | Default `false` |
| `hasSessions` | `Boolean` | |
| `lastRollBackDate` | `LocalDate` | Set by rollback operations |
| `lastRollBackSessionId` | `Integer` | |
| `lastRollBackVerificationDate` | `LocalDate` | |
| `createdAt` | `LocalDateTime` | `@CreationTimestamp` |
| `updatedAt` | `LocalDateTime` | `@UpdateTimestamp` |
| `createdBy` | `String` | |
| `updatedBy` | `String` | |
| `deletedBy` | `String` | |

**Relationships:**
- `@OneToMany(mappedBy="moduleType", cascade=CascadeType.REMOVE)` → `List<ReconStatus>`
- `@OneToMany(mappedBy="moduleType", cascade=CascadeType.ALL, orphanRemoval=true)` → `List<ModuleSession>`
- `@OneToMany(mappedBy="moduleType", fetch=LAZY)` → `List<GlMaintenance>`

**ReconType enum values:** `MOBILE`, `NOSTROS`, `CARDS`, `IMTS`, `ATM`, `PESALINK`, `CONTROLLED`, `MPESA_FLOAT`, `FLOAT`, `VISASETTLEMENTS`, `UTILITIES`, `CLEARING`, `BRANCH`, `FINANCE`, `HR`, `CREDIT`

Types supporting date-range queries: `HR`, `FINANCE`, `UTILITIES`

---

## Data Model — ModuleSession {#data-model-session}

**Entity:** `ModuleSession`  
**Table:** `module_sessions`

| Column | Java type | Notes |
|---|---|---|
| `id` | `Long` | PK, IDENTITY |
| `sessionName` | `String` | Required; unique per module |
| `sessionOrder` | `Integer` | Required; sequential from 1; default 0 |
| `module_type_id` | `Long` (FK) | `@ManyToOne(LAZY)` → `ModuleType`; `NOT NULL` |

Session constraints enforced in service: minimum 2, maximum 3 sessions per module; names must be unique (case-insensitive); orders must be unique and sequential starting from 1 (no gaps).

---

## Request DTO {#dto}

**Class:** `ModuleRequestDTO`

| Field | Type | Constraints |
|---|---|---|
| `moduleName` | String | `@NotBlank`; `@Pattern(^[a-zA-Z0-9 _-]+$)` |
| `processType` | `ProcessType` | `@NotNull` |
| `reconType` | `ReconType` | `@NotNull` |
| `subsidiaryId` | Long | `@NotNull` |
| `status` | Boolean | Optional; default `true` |
| `isThirdPartyCombinedFiles` | Boolean | Default `false` |
| `isCoreCombinedFiles` | Boolean | Default `false` |
| `hasManyToManyMatching` | Boolean | Default `false` |
| `hasManyToManyManualMatching` | Boolean | Default `false` |
| `byPassNormalMatching` | Boolean | Default `false` |
| `autoBalanceMatching` | Boolean | Default `false` |
| `autoCleanDuplicates` | Boolean | Default `false` |
| `glNumberMatchWithStatementAccount` | Boolean | Default `false` |
| `hasVarianceCheck` | Boolean | Default `false` |
| `hasSourceBalance` | Boolean | Default `false` |
| `hasDestBalance` | Boolean | Default `false` |
| `autoPosting` | Boolean | Default `false` |
| `postingFile` | Boolean | Default `false` |
| `hasBridgeFile` | Boolean | Default `false` |
| `openManualMatching` | Boolean | Default `false` |
| `hasSessions` | Boolean | Default `false` |
| `skipBalanceCarryForward` | Boolean | Default `false` |
| `postVarianceCheck` | Boolean | Optional |
| `creditAmortizationEnabled` | Boolean | Default `false` |
| `sessions` | `List<ModuleSessionRequestDTO>` | Required when `hasSessions=true` |

**ModuleSessionRequestDTO:**
- `sessionName`: `@NotBlank`
- `sessionOrder`: `@NotNull`, `@Min(1)`

---

## POST `/api/v1/module-type/create` — Create Module Type {#create}

**Request body:** `ModuleRequestDTO` (JSON, `@Valid`)

**Success response:** `200 OK`
```json
{ "message": "Module type created successfully", "statusCode": 200 }
```

**Business logic:**
1. Checks `moduleTypeRepo.findByModuleName(name)` — throws `DuplicateKeyException` and logs `FAILED` audit if exists.
2. Copies DTO fields to new `ModuleType` via `BeanUtils.copyProperties`.
3. Sets `subsidiary` reference using `subsidiaryId` from DTO.
4. If `hasSessions = true`: validates sessions (min 2, max 3; unique names; sequential orders starting at 1), creates and links `ModuleSession` entities.
5. Sets `createdBy` from authenticated principal.
6. Saves via `moduleTypeRepo.save(...)`.
7. Logs `AuditEventType.CREATE / SUCCESS` to `MODULE_TYPE_CONFIGURATIONS`.

**Error responses:**

| Condition | HTTP status |
|---|---|
| Duplicate `moduleName` | 409 `DuplicateKeyException` |
| Session count < 2 or > 3 | 400 `ResourceValidationException` |
| Duplicate session names or orders | 400 `ResourceValidationException` |
| Non-sequential session orders | 400 `ResourceValidationException` |
| Validation failure | 400 |

---

## PUT `/api/v1/module-type/update/{id}` — Update Module Type {#update}

**Path param:** `id` (Long)  
**Request body:** `ModuleRequestDTO` (JSON, `@Valid`)

**Success response:** `200 OK`
```json
{ "message": "Module type updated successfully" }
```

**Business logic:**
1. Loads entity by `id` — throws `ResourceNotFoundException` if missing.
2. Captures old values for audit diff: `moduleName`, `hasSessions`, `reconType`, `processType`.
3. Copies DTO fields via `BeanUtils.copyProperties`, excluding `id`, `createdBy`, `createdAt`, `updatedAt`, `sessions`.
4. Handles session updates:
   - `hasSessions = true`: validates sessions, matches existing sessions by name and updates, adds new ones.
   - `hasSessions = false`: clears existing sessions.
5. Sets `updatedBy` from authenticated principal.
6. Saves and logs audit diff map.

---

## PUT `/api/v1/module-type/soft-delete/{id}` — Soft delete {#soft-delete}

> Note: This endpoint uses `PUT`, not `DELETE`.

**Path param:** `id` (Long)

**Success response:** `200 OK`
```json
{ "message": "Module type deactivated successfully" }
```

**Business logic:**
1. Loads entity — throws `ResourceNotFoundException` if missing.
2. Sets `status = false`, `deletedBy` and `updatedBy` from authenticated principal.
3. Saves entity.
4. Logs `AuditEventType.DELETE / SUCCESS`.

---

## GET `/api/v1/module-type/getAll` — Get all (paginated) {#get-all}

**Query parameters:**

| Param | Type | Default | Description |
|---|---|---|---|
| `page` | int | `0` | Zero-based page index |
| `size` | int | `10` | Page size |
| `sortBy` | String | `"id"` | Sort field |
| `direction` | String | `"ASC"` | `"ASC"` or `"DESC"` |
| `policyIds` | `List<Long>` | optional | Filter by policy IDs |
| `reconType` | `ReconType` | optional | Filter by recon type |

**Repository call:** `moduleTypeRepo.searchModulesByPolicies(policyIds, reconType, pageable)` — supports `NULL` parameters (returns all when not filtered).

The repository uses `@EntityGraph` to eager-load `glMaintenances` and `glMaintenances.currencies`.

**Success response:** `200 OK` — paginated `Page<ModuleTypeResponseDTO>`.

---

## GET `/api/v1/module-type/search` — Search {#search}

**Query parameters:**

| Param | Type | Required |
|---|---|---|
| `keyword` | String | Yes |
| `page` | int | No (default `0`) |
| `size` | int | No (default `10`) |
| `sortBy` | String | No |
| `direction` | String | No |

**JPQL query:**
```sql
SELECT s FROM ModuleType s WHERE
  LOWER(s.moduleName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(s.createdBy)  LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(s.updatedBy)  LIKE LOWER(CONCAT('%', :keyword, '%'))
```

> Note: Search covers `moduleName`, `createdBy`, and `updatedBy`. It does not search by `reconType` or `processType`.

---

## GET `/api/v1/module-type/{id}` — Get by ID {#get-by-id}

**Path param:** `id` (Long)

**Success response:** `200 OK` — `ModuleTypeResponseDTO` including linked GL accounts, sessions, subsidiary name.

Repository uses `@EntityGraph` to eager-load `glMaintenances` and `glMaintenances.currencies`.

**Error response:** `404` via `ResourceNotFoundException` if not found.

---

## GET `/api/v1/module-type/getSessionsPergl/{moduleTypeId}` — Sessions by module {#sessions-by-module}

Returns sessions for a module type, ordered by `sessionOrder` ascending.

**Path param:** `moduleTypeId` (Long)

Throws `ResourceValidationException` if `hasSessions = false` for the given module.

---

## GET `/api/v1/module-type/getSessionsPerglId/{glMaintenanceId}` — Sessions by GL {#sessions-by-gl}

Returns sessions for the module type that owns the given GL account, ordered by `sessionName`.

**Path param:** `glMaintenanceId` (Long)

---

## GET `/api/v1/module-type/with-permission` — Modules with permission {#with-permission}

Returns modules filtered by a policy permission string. Used internally by the reconciliation engine to scope which modules a user may operate on.

**Query param:** `permission` (String)

Reads `CustomAuthenticationToken` from `SecurityContextHolder`, calls `policyEnforcer` to resolve permitted module IDs, fetches latest recon management records for those modules, and returns `List<ModuleNameIdDTO>` with analytics.

---

## Export/Import endpoints {#export-import}

**Controller:** `ModuleFullExportController`  
**Base path:** `/api/v1/module-export`

| Method | Path | Description |
|---|---|---|
| GET | `/{moduleTypeId}` | Export full module + all children as JSON |
| GET | `/gl/{glMaintenanceId}` | Export single GL + its children as JSON |
| POST | `/import` | Import full module from JSON payload |
| POST | `/gl/import?moduleTypeId={id}` | Import GL into an existing module |
| DELETE | `/{moduleTypeId}/hard-delete` | Permanently delete module + all children (cascade) |

**Export scope** includes: module_type, subsidiary, module_sessions, gl_maintenance, currencies, file configs, Global File Reader configs (columns, line filters, value bindings, trantype filters), balance rules, summary configs, matching configs, transaction pair identifiers, matching rules, duplicate key identifiers, charge identifiers, recon statuses, status conditions, preprocessing configurations.

The hard-delete uses database cascade to remove all child entities. It is irreversible.

---

## Repository queries {#repository}

**Interface:** `ModuleTypeRepo extends JpaRepository<ModuleType, Long>`

| Method | Used by |
|---|---|
| `findByModuleName(String)` | Duplicate check on create |
| `findBySearch(String keyword, Pageable)` | Search endpoint |
| `findById(Long)` with `@EntityGraph` | getById; eager-loads GL accounts + currencies |
| `findAll(Pageable)` with `@EntityGraph` | Eager-loaded list (if called directly) |
| `searchModulesByPolicies(List<Long>, ReconType, Pageable)` | getAll with optional policy/recon filters |

**searchModulesByPolicies JPQL:**
```sql
SELECT m FROM ModuleType m
WHERE (:reconType IS NULL OR m.reconType = :reconType)
AND (
    :policyId IS NULL
    OR EXISTS (
        SELECT 1 FROM PolicyModule pm
        WHERE pm.moduleType = m
        AND pm.policiesConfig.id IN :policyId
    )
)
```

---

## Audit logging {#audit}

All mutating operations call `AuditTrailProvider.log(...)` with:
- **Resource:** `"MODULE_TYPE_CONFIGURATIONS"`
- **Event type:** `CREATE`, `UPDATE`, or `DELETE`
- **Status:** `SUCCESS` or `FAILED`
- **Changes map:** field-level diff on update; `status` diff on soft delete.
- **Actor:** authenticated user's full name or email.

---

## Frontend service calls {#frontend}

Angular service: `ConfigshandlerService`  
Base URL fields:
- `moduleType_url = environment.apiUrl + "/api/v1/module-type"`
- `module_export_url = environment.apiUrl + "/api/v1/module-export"`

| Service method | HTTP call |
|---|---|
| `getTableModuleTypes(page, size, sortBy, direction)` | `GET /api/v1/module-type/getAll` |
| `searchAllModuleTypes({page, size, sortBy, direction, searchValue})` | `GET /api/v1/module-type/search` |
| `getAllModuleTypes(page, size, sortBy, direction)` | `GET /api/v1/module-type/getAll` |
| `createModule(payload)` | `POST /api/v1/module-type/create` |
| `updateModuleType(id, payload)` | `PUT /api/v1/module-type/update/{id}` |
| `deleteModuleType(id)` | `PUT /api/v1/module-type/soft-delete/{id}` |
| `hardDeleteModuleType(id)` | `DELETE /api/v1/module-export/{id}/hard-delete` |
| `getModuleTypeById(id)` | `GET /api/v1/module-type/{id}` |
| `exportModuleType(id)` | `GET /api/v1/module-export/{id}` |
| `importModuleType(payload)` | `POST /api/v1/module-export/import` |

---

## Known edge cases {#edge-cases}

1. **Soft delete uses PUT not DELETE:** `PUT /api/v1/module-type/soft-delete/{id}` — callers must use `PUT`, not `HTTP DELETE`, for deactivation.

2. **Session validation is service-layer only:** The DTO does not carry `@Valid` constraints that enforce session count or uniqueness; these checks live in the service. Invalid session configurations return `ResourceValidationException` at runtime.

3. **No moduleName uniqueness check on update:** The create path checks for duplicate `moduleName`. The update path does not — two modules could end up with the same name if the name is changed to one already in use.

4. **Search does not cover reconType or processType:** Filtering by category (e.g. "find all MOBILE modules") is only available via the `reconType` param on `/getAll`, not via `/search`.

5. **EntityGraph eager loading on getById and findAll:** Both endpoints eager-load `glMaintenances` and `glMaintenances.currencies`. For modules with many GL accounts this can produce large payloads; consider pagination at the GL level for detail views.

6. **Hard delete is irreversible:** `DELETE /api/v1/module-export/{id}/hard-delete` cascades through all children. There is no confirmation at the API level — confirmation is UI-only.
