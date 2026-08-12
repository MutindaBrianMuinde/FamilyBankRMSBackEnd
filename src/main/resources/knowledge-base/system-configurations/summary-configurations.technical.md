---
module: System Configurations
feature: Summary Configurations
doc_type: technical
doc_id: summary-configurations-technical
version: 1
last_updated: 2026-08-12
---

# Summary Configurations — Technical Reference

> System Configurations > Summary Configurations

## Entity model — SummaryConfig {#entity}

**Table:** `summary_config`

| Field | Java type | Column | Constraints | Notes |
|---|---|---|---|---|
| `id` | `Long` | `id` | PK, auto-increment | — |
| `moduleType` | `ModuleType` | `module_type_id` | FK, nullable | ManyToOne; no fetch type specified (defaults to EAGER) |
| `summaryComputationTree` | `String` | `summary_computation_tree` | NOT NULL, TEXT | JSON string; structured object `{ version, displayColumns, calculations, sheet? }` |
| `customBalances` | `String` | `custom_balances` | nullable, TEXT | JSON map of custom balance definitions keyed by `balance_custom_balance_{name}` |
| `statuses` | `String` | `statuses` | nullable, TEXT | JSON array of status configuration objects |
| `movementSection` | `String` | `movement_section` | nullable, TEXT | JSON object `{ enabled, outputName, displayColumns }` |
| `balances` | `String` | `balances` | nullable, TEXT | JSON array of balance objects `{ type, from }` |
| `submissionSource` | `String` | `submission_source` | nullable | `"WORKSHEET"` or `"BUILDER"` — set by the Angular form |
| `summaryScope` | `String` | `summary_scope` | nullable | `"GENERAL"` or `"PER_GL"` (normalized to uppercase) |
| `branchMode` | `String` | `branch_mode` | nullable | `"ACCUMULATED"` or `"PER_BRANCH"` (only meaningful for BRANCH-type modules) |
| `glMaintenanceId` | `Long` | `gl_maintenance_id` | nullable | Single GL ID; used for PER_GL scope with a single GL |
| `glMaintenanceIds` | `String` | `gl_maintenance_ids` | nullable, TEXT | JSON array of GL IDs; used for PER_GL scope with multiple GLs |
| `headerConfig` | `String` | `header_config` | nullable, TEXT | JSON array of header row objects |
| `headerOrientation` | `String` | `header_orientation` | nullable | `"HORIZONTAL"` or `"VERTICAL"` (normalized; defaults to HORIZONTAL) |
| `isActive` | `Boolean` | `is_active` | nullable | Active/inactive flag |
| `createdBy` | `String` | `created_by` | nullable | Set from `UserService.getFullNameOrEmail()` |
| `createdAt` | `Date` | `created_at` | nullable | `new Date()` set manually in service (not `@CreationTimestamp`) |
| `updatedBy` | `String` | `updated_by` | nullable | Set on update |
| `updatedAt` | `Date` | `updated_at` | nullable | `new Date()` set manually in service (not `@UpdateTimestamp`) |

**Notes:**
- Uses `java.util.Date`, not `java.time.LocalDateTime`.
- No `@SQLDelete`, `@Where`, or soft-delete pattern — deletes are hard SQL DELETEs.
- All structured data (balances, statuses, computationTree, etc.) is stored as JSON strings in TEXT columns.
- `moduleType` FK is nullable at the JPA level; `@JoinColumn(name = "module_type_id")` with no `nullable = false`.

---

## DTOs {#dtos}

### SummaryConfigCreateRequest

| Field | Java type | Notes |
|---|---|---|
| `moduleTypeId` | `Long` | Required; loaded from ModuleTypeRepo |
| `summaryComputationTree` | `Map<String, Object>` | The full computation tree; serialized to JSON on save |
| `customBalances` | `Map<String, Object>` | Custom balance definitions |
| `balances` | `List<Map<String, Object>>` | Balance entries |
| `statuses` | `List<Map<String, Object>>` | Status section configs |
| `movementSection` | `Map<String, Object>` | Movement breakdown section config |
| `submissionSource` | `String` | "WORKSHEET" or "BUILDER" |
| `summaryScope` | `String` | Raw scope string; normalized in service |
| `branchMode` | `String` | Raw branch mode; normalized in service |
| `glMaintenanceId` | `Long` | Single GL ID for PER_GL scope |
| `glMaintenanceIds` | `List<Long>` | Multiple GL IDs for PER_GL scope |
| `headerConfig` | `List<Map<String, Object>>` | Header row definitions |
| `headerOrientation` | `String` | Raw orientation string; normalized in service |

No Jakarta validation annotations — all validation is in the service layer.

### SummaryConfigUpdateRequest

Same fields as `SummaryConfigCreateRequest` plus:

| Field | Java type | Notes |
|---|---|---|
| `isActive` | `Boolean` | Allows activating/deactivating the config |

All fields are nullable in the update request — the service patches only non-null fields.

### SummaryConfigResponseDTO

| Field | Java type | Notes |
|---|---|---|
| `id` | `Long` | — |
| `moduleTypeId` | `Long` | — |
| `summaryComputationTree` | `Object` | Deserialized from JSON; `getById` applies `transformComputationTree` for backward compatibility |
| `customBalances` | `Object` | Deserialized from JSON |
| `balances` | `Object` | Deserialized from JSON |
| `statuses` | `Object` | Deserialized from JSON |
| `movementSection` | `Object` | Deserialized from JSON |
| `isActive` | `Boolean` | — |
| `submissionSource` | `String` | — |
| `summaryScope` | `String` | Normalized uppercase value |
| `branchMode` | `String` | Normalized uppercase value |
| `glMaintenanceId` | `Long` | — |
| `glMaintenanceIds` | `List<Long>` | Parsed from JSON string |
| `headerConfig` | `Object` | Deserialized from JSON |
| `headerOrientation` | `String` | — |
| `createdBy` | `String` | — |
| `createdAt` | `Date` | — |
| `updatedBy` | `String` | — |
| `updatedAt` | `Date` | — |

---

## REST endpoints {#endpoints}

Base path: `/api/v1/summary`

### POST /api/v1/summary/config — Create summary configuration {#create}

**Request body:** `SummaryConfigCreateRequest`

**Service logic:**
1. Loads `ModuleType`; throws `ResourceNotFoundException` if not found.
2. `validateNoDuplicateOutputNames(summaryComputationTree)` — scans `calculations[].computed_name` and `sheet.cells[].outputName` for duplicates (case-insensitive, whitespace-normalized). Throws `IllegalArgumentException` if duplicates found.
3. `validateDerivedWorksheetCells(summaryComputationTree)` — for each cell with `kind = "derived"`, validates the `source` field against the pattern `derived::{...}||op={operator}||value={encoded}`. Operators allowed: `plus`, `minus`, `multiple`, `divide`. Throws `IllegalArgumentException` on invalid payload.
4. `normalizeSummaryScope(request.summaryScope)` — null/blank → `"GENERAL"`; else `trim().toUpperCase()`.
5. `normalizeBranchMode(moduleType, request.branchMode)` — if module is not `ReconType.BRANCH` → `"ACCUMULATED"`; if BRANCH and value is `"PER_BRANCH"` → `"PER_BRANCH"`; else `"ACCUMULATED"`.
6. `glMaintenanceId` set only when `summaryScope = "PER_GL"`; else null.
7. `normalizeGlIds(scope, glMaintenanceId, glMaintenanceIds)` — for non-PER_GL → empty list; for PER_GL → prefers `glMaintenanceIds`, falls back to `glMaintenanceId`.
8. `enforceSummaryScopeUniqueness(null, moduleTypeId, scope, branchMode, requestedGlIds)` — see uniqueness section.
9. Builds `SummaryConfig` entity; sets `isActive = true`, `createdBy`, `createdAt = new Date()`.
10. Saves and returns `200 OK` with `EntityResponse` (no entity body, only message).

**Response:** `200 OK` (not 201 Created) with `EntityResponse<SummaryConfig>` — note: entity body is the `SummaryConfig` entity, not a DTO.

**Errors:**
- `ResourceNotFoundException` — module type not found.
- `IllegalArgumentException` (returned as 400) — duplicate output names or invalid derived cell payload.
- `IllegalStateException` (returned as 500 via controller catch) — scope uniqueness violation.

---

### GET /api/v1/summary/config — Get all summary configurations {#get-all}

Returns all `SummaryConfig` records mapped to `SummaryConfigResponseDTO`.

No pagination, filtering, or sorting. `findAll()` is called directly.

**Response:** `200 OK` with `EntityResponse<List<SummaryConfigResponseDTO>>`.

> The Angular service sends `page`, `size`, `sort`, `order` params but they are ignored by the backend.

---

### GET /api/v1/summary/config/{id} — Get by ID {#get-by-id}

Loads `SummaryConfig` by ID; throws `ResourceNotFoundException` if not found.

After `toResponse()`, applies `transformComputationTree(json, moduleTypeId, balancesJson, statusesJson)`:
- If the stored JSON already contains a `calculations` key → returned as-is (structured format).
- If the stored JSON uses the old flat format (`value_N`, `operator_N`, `computed_value_name_N` keys) → converts to structured `{ balances, statuses, calculations }` format, resolving status IDs from `ReconStatusRepo`.

**Response:** `200 OK` with `EntityResponse<SummaryConfigResponseDTO>`.

---

### PUT /api/v1/summary/config/{id} — Update summary configuration {#update}

**Path variable:** `id` (Long)

**Request body:** `SummaryConfigUpdateRequest`

**Service logic (patch-style — updates only non-null fields):**
1. Loads existing config by ID.
2. If `moduleTypeId` provided: reloads module type.
3. If `summaryComputationTree` provided: runs both validation methods.
4. Each optional field (`customBalances`, `balances`, `statuses`, `movementSection`, `submissionSource`) updated only if non-null.
5. If `summaryScope` provided: normalizes and clears `glMaintenanceId`/`glMaintenanceIds` if new scope is not PER_GL.
6. `branchMode` always re-normalized using current (possibly updated) module type.
7. If `glMaintenanceId` or `glMaintenanceIds` provided: updates the respective field.
8. Runs `enforceSummaryScopeUniqueness(config.id, ...)` with the current (patched) state to allow self-overlap.
9. If `headerConfig` or `headerOrientation` provided: updates.
10. If `isActive` provided: updates the flag.
11. Sets `updatedBy`, `updatedAt = new Date()`, saves.

**Response:** `200 OK` with `EntityResponse<SummaryConfigResponseDTO>` containing the updated DTO.

---

### DELETE /api/v1/summary/config/{id} — Delete summary configuration {#delete}

Loads by ID (`findById`); throws `ResourceNotFoundException` if not found. Calls `summaryConfigRepo.delete(config)` — hard delete.

**Response:** `200 OK` with `EntityResponse<null>` and message `"Summary configuration deleted successfully"`.

> Note: returns `200 OK`, not `204 No Content`.

---

### GET /api/v1/summary/get-summary-file — Generate Excel summary file {#get-summary-file}

Produces a downloadable Excel file containing the reconciliation summary computed from stored configuration.

**Query params:**

| Param | Required | Type | Description |
|---|---|---|---|
| `reconDate` | Yes | `Date` (yyyy-MM-dd) | The reconciliation date |
| `moduleTypeId` | No | `Long` | The module type; if null, resolved from `glMaintenanceId` |
| `glMaintenanceId` | No | `Long` | Single GL; triggers per-GL sheet generation |
| `sessionId` | No | `Long` | Session filter |
| `branchCode` | No | `String` | Branch filter |
| `layout` | No | `String` | Default `"accumulated"`; set `"per_gl"` to produce one sheet per GL |
| `startDate` | No | `Date` (yyyy-MM-dd) | Optional start date for range calculations |

**Resolution logic:**
- If `moduleTypeId` is null and `glMaintenanceId` is provided: resolves `moduleTypeId` from the GL's `ModuleType`.
- If `glMaintenanceId` provided: calls `summaryService.generateSummaryExcelForGl(...)`.
- If `layout = "per_gl"` and no `glMaintenanceId`: calls `summaryService.generateSummaryExcelPerGlSheets(...)`.
- Otherwise: calls `summaryService.generateSummaryExcel(...)`.

**Response:** `200 OK` with `Content-Type: application/octet-stream` and `Content-Disposition: attachment; filename=...`.

**File name patterns:**

| Condition | File name |
|---|---|
| Branch filter + per-GL layout | `branch_{code}_Summary_PerGL_{date}_Module_{name}.xlsx` |
| Branch filter, accumulated | `branch_{code}_Summary_{date}_Module_{name}.xlsx` |
| Per-GL layout, no branch | `Summary_PerGL_{date}_Module_{name}.xlsx` |
| Default | `Summary_{date}_Module_{name}.xlsx` |

**Error:** `500` with null body on exception.

---

### GET /api/v1/summary/preview-values — Preview calculation values {#preview-values}

Returns a lightweight JSON preview of the computed summary values (label + numeric value per row) without generating an Excel file.

**Query params:** `reconDate` (required), `moduleTypeId`, `glMaintenanceId`, `sessionId`, `branchCode`.

**Response:** `200 OK` with `List<SummaryService.SummaryPreviewRow>`.

**Errors:**
- `422 Unprocessable Entity` — `IllegalStateException` from `SummaryService.getSummaryPreviewValues()`.
- `500` with error message body on other exceptions.

---

## Scope uniqueness enforcement {#uniqueness}

Method: `enforceSummaryScopeUniqueness(currentId, moduleTypeId, scope, branchMode, requestedGlIds)`

1. Loads all configs with same `moduleTypeId + summaryScope` via `findAllByModuleTypeIdAndSummaryScope`.
2. Skips the record being updated (`currentId` matches).
3. Skips configs with a different normalized `branchMode`.
4. For non-PER_GL scope: if any matching config exists → `IllegalStateException("A {scope} summary configuration already exists for this module and branch mode {branchMode}")`.
5. For PER_GL scope: collects the existing config's `glMaintenanceId` + parsed `glMaintenanceIds`. If any requested GL ID appears in that set → `IllegalStateException("A PER_GL summary configuration already exists for one or more selected GLs under branch mode {branchMode}")`.

---

## Computation tree structure {#computation-tree}

The `summaryComputationTree` column stores a JSON object. The current format (version 2):

```json
{
  "version": 2,
  "displayColumns": [
    { "type": "field", "field": "rrn", "label": "Ref No" },
    { "type": "template", "field": "", "label": "Custom", "template": "..." }
  ],
  "calculations": [
    {
      "computed_name": "variance",
      "expression": {
        "type": "group",
        "id": "...",
        "items": [
          { "type": "source", "id": "...", "source": "balance_closing_balance_source" },
          { "type": "operator", "id": "...", "operator": "minus" },
          { "type": "source", "id": "...", "source": "balance_closing_balance_destination" }
        ]
      }
    }
  ],
  "sheet": {
    "cells": {
      "A1": { "address": "A1", "kind": "section", "outputName": "Opening Balances" },
      "A2": { "address": "A2", "kind": "source", "source": "balance_opening_balance_source", "outputName": "OB Source" }
    },
    "sheets": [{ "id": "...", "name": "Sheet 1", "cells": {}, "selectedCellAddress": "A1" }],
    "activeSheetId": "..."
  }
}
```

For worksheet mode: `sheet` key is present. For grouped builder mode: only `calculations` key is present. Both modes serialize `calculations` as a list.

**Backward compatibility:** `getById` applies `transformComputationTree` which handles the old flat format (`value_1`, `operator_1`, `computed_value_name_1`) and converts it to the structured format. `getAll` does not transform — it returns raw JSON.

---

## Balance source key convention {#balance-keys}

Angular constructs balance source keys in the format:

| Balance type | From | Key pattern |
|---|---|---|
| Standard (e.g., closing_balance) | SOURCE | `balance_closing_balance_source` |
| Standard | DESTINATION | `balance_closing_balance_destination` |
| Standard | SWEEPING_SUMMARY | `balance_closing_balance_sweeping_summary` |
| Standard | REVENUE_COLLECTION | `balance_closing_balance_revenue_collection` |
| CUSTOM_BALANCE (name = "my balance") | any | `balance_custom_balance_my_balance` |

For per-file and per-branch variants, metadata is encoded with `|` separators:
`balance_closing_balance_source|tag=FileName|type=CORE`
`balance_closing_balance_source|branchCode=001|branchName=Branch%20Name`

These encoded keys are stored inside `summaryComputationTree.calculations[].expression` leaf nodes and must be decoded by the backend `SummaryService` during Excel generation.

---

## Derived worksheet cell validation {#derived-cells}

Method: `validateDerivedWorksheetCells(summaryComputationTree)`

For each cell where `kind = "derived"`:
- The `source` field must start with `"derived::"`.
- After the prefix, tokens are split by `"||"`.
- A `value=` token is required and must be non-blank (URL-decoded).
- If an `op=` token is present, the operator must be one of: `plus`, `minus`, `multiple`, `divide`.

Invalid derived cells throw `IllegalArgumentException("Invalid derived value payload at worksheet cell {address}")`.

---

## Repository — SummaryConfigRepository {#repository}

```
extends JpaRepository<SummaryConfig, Long>
```

| Method | Return type | Notes |
|---|---|---|
| `findByModuleTypeId(Long)` | `Optional<SummaryConfig>` | Returns first match; used for backward-compat lookups |
| `findByModuleTypeIdAndSummaryScope(Long, String)` | `Optional<SummaryConfig>` | Single config lookup |
| `findByModuleTypeIdAndSummaryScopeAndGlMaintenanceId(Long, String, Long)` | `Optional<SummaryConfig>` | PER_GL single-GL lookup |
| `findAllByModuleTypeIdAndSummaryScope(Long, String)` | `List<SummaryConfig>` | Used by uniqueness enforcement |

Standard JPA: `findById`, `findAll`, `save`, `delete`.

---

## Audit logging {#audit}

No audit trail. `SummaryConfigService` does not inject or use `AuditTrailProvider`. No audit events are produced for any CRUD operation. Traceability is limited to `createdBy`/`updatedBy` fields on the entity.

---

## Edge cases {#edge-cases}

1. **Delete returns 200, not 204** — `deleteConfig()` returns `ResponseEntity.ok(response)` with an `EntityResponse<null>` body, not 204 No Content. Callers expecting 204 will not see it.

2. **`getAll()` does not transform computation tree** — `toResponse()` deserializes the stored JSON as-is. If a config was stored in the old flat format, `getAll()` returns the flat JSON while `getById()` returns the transformed structured format. Clients reading from the list vs. the detail endpoint may see different tree shapes.

3. **No audit logging** — Unlike Upload File Configurations, this service does not even inject `AuditTrailProvider`. There is no audit trail for creates, updates, or deletes.

4. **`create()` response returns the raw entity, not a DTO** — `EntityResponse<SummaryConfig>` is returned with the `SummaryConfig` entity as the body. For all other endpoints, `SummaryConfigResponseDTO` is used. This inconsistency means the create response includes only entity fields (no deserialized JSON sub-objects).

5. **`moduleType` FK is nullable in DDL** — no `nullable = false` in the `@JoinColumn`. A `null` moduleType would cause a `NullPointerException` in `toResponse()` when accessing `config.getModuleType().getId()`.

6. **`glMaintenanceId` cleared only on scope change** — `updateConfig()` sets `glMaintenanceId = null` only when `summaryScope` changes to a non-PER_GL value. If `summaryScope` is not provided in the update request, an existing `glMaintenanceId` remains even if the logical scope no longer requires it.

7. **Uniqueness check uses string-compared `branchMode`** — `normalizeBranchMode` is called twice in `enforceSummaryScopeUniqueness`: once on the incoming request and once on each stored config. If the stored `branchMode` column contains an unexpected value (e.g., null), `normalizeBranchMode` may return `"ACCUMULATED"` even for BRANCH modules, causing incorrect skip logic.

8. **Old flat-format computation tree in `getById`** — `transformComputationTree` uses `reconStatusRepo.findStatusIdByStatusNameAndModuleTypeIdAndConditionCategory` to resolve status IDs. If that query returns empty, the transformed `statuses` array will have blank `statusId` fields, which may cause issues in the Angular form during edit.

9. **`customBalances` serialization inconsistency** — on create, `customBalances` is serialized from `request.getCustomBalances()` (a `Map<String, Object>`) via `objectMapper.writeValueAsString`. On update, it is re-serialized with `toJson(request.getCustomBalances())`. The Angular payload uses dotted key names (`balance_custom_balance_my_balance`); there is no server-side validation that these keys match the balance entries in `summaryComputationTree`.

10. **Draft persistence in localStorage** — the Angular add form persists progress to `localStorage` under key `summary_config_draft`. The draft is not cleared on logout. A subsequent user on the same browser may see the previous user's draft when navigating to the add page.
