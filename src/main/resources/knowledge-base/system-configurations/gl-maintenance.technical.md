---
module: System Configurations
feature: GL Maintenance
doc_type: technical
doc_id: gl-maintenance-technical
version: 1
last_updated: 2026-08-12
---

# GL Maintenance — Technical Documentation

> Backend module: `co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs`  
> Base URL: `/api/v1/gl-maintenance`

## Overview {#overview}

`GlMaintenance` is the GL account entity. Each GL belongs to one `ModuleType` (`@ManyToOne`) and is linked to one or more `Currency` records (`@ManyToMany` via `gl_maintenance_currencies`). GL accounts use a **maker-checker approval workflow**: every create or update sets `approvalStatus = PENDING` and `status = false`; a second user calls `/approve/{id}` to flip `approvalStatus = APPROVED` and `status = true`. Only approved GLs participate in reconciliation. Audit events are logged for CREATE, UPDATE, APPROVE, REJECT, READ, and DELETE operations.

---

## Data Model {#data-model}

**Entity:** `GlMaintenance`  
**Table:** `gl_maintenance`  
**Unique constraint:** `uk_gl_maintenance` on (`gl_number`, `gl_name`, `module_type_id`)

| Column | Java type | Notes |
|---|---|---|
| `id` | `Long` | PK, IDENTITY |
| `glName` | `String` | Required; max 100; unique per module type |
| `glNumber` | `String` | Required; max 100; unique per module type |
| `statementAccountNumber` | `String` | Optional; max 100 |
| `moduleType` | `ModuleType` | `@ManyToOne(LAZY)`; `@JoinColumn(nullable=false)` |
| `currencies` | `List<Currency>` | `@ManyToMany(LAZY)`; `@JoinTable("gl_maintenance_currencies")` |
| `tolerance` | `BigDecimal` | Reconciliation tolerance amount |
| `accessFee` | `Integer` | Default `0` |
| `status` | `Boolean` | `false` when PENDING/REJECTED; `true` when APPROVED |
| `allowFileMiss` | `Boolean` | Default `false`; allows recon to run when file is absent |
| `flagVarianceAsCharge` | `Boolean` | Default `false`; treats variance as charge during posting |
| `approvalStatus` | `ApprovalStatus` enum | `PENDING`, `APPROVED`, `REJECTED`; default `PENDING` |
| `requestedBy` | `String` | User who created or last edited |
| `verifiedBy` | `String` | User who approved or rejected |
| `reason` | `String` | Rejection reason; cleared on re-edit |
| `createdAt` | `LocalDateTime` | `@CreationTimestamp` |
| `updatedAt` | `LocalDateTime` | `@UpdateTimestamp` |
| `createdBy` | `String` | |
| `updatedBy` | `String` | |
| `deletedBy` | `String` | |

---

## Request / Response DTO {#dto}

**Class:** `GlMaintenanceDTO` (used for both request and response)

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `id` | Long | — | Response only |
| `glName` | String | `@NotBlank` | |
| `glNumber` | String | `@NotBlank` | |
| `statementAccountNumber` | String | — | Optional |
| `moduleTypeId` | Long | `@NotNull` | |
| `moduleTypeName` | String | — | Response only |
| `currencyIds` | `List<Long>` | — | Required on create/update |
| `currencyNames` | `List<String>` | — | Response only |
| `branchIds` | `List<Long>` | — | Optional; used when `reconType = BRANCH` |
| `tolerance` | BigDecimal | — | |
| `accessFee` | Integer | — | Default `0` |
| `status` | Boolean | — | |
| `allowFileMiss` | Boolean | — | |
| `flagVarianceAsCharge` | Boolean | — | |
| `approvalStatus` | `ApprovalStatus` | — | Response only |
| `reason` | String | — | Rejection reason; response only |
| `createdBy` | String | — | Response only |
| `verifiedBy` | String | — | Response only |

---

## POST `/api/v1/gl-maintenance` — Create GL account {#create}

**Request body:** `GlMaintenanceDTO` (JSON, `@Valid`)

**Success response:** `201 CREATED` — `GlMaintenanceDTO`

**Business logic:**
1. Fetches all `Currency` records by `currencyIds` — throws if any ID not found.
2. Fetches `ModuleType` by `moduleTypeId` — throws if not found.
3. Duplicate check: `existsByGlNameIgnoreCaseAndGlNumberAndModuleType_Id(name, number, moduleTypeId)` — throws `DuplicateResourceException` if match found.
4. Maps DTO to new `GlMaintenance` entity.
5. Sets `approvalStatus = PENDING`, `status = false`, `requestedBy`, `createdBy` from authenticated principal.
6. Saves entity.
7. Logs `AuditEventType.CREATE / SUCCESS`.

**Error responses:**

| Condition | HTTP status |
|---|---|
| Duplicate GL name + number under same module type | 409 |
| Module type or currency not found | 404 |
| Validation failure | 400 |

---

## PUT `/api/v1/gl-maintenance/{id}` — Update GL account {#update}

**Path param:** `id` (Long)  
**Request body:** `GlMaintenanceDTO` (JSON, `@Valid`)

**Success response:** `200 OK` — `GlMaintenanceDTO`

**Business logic:**
1. Loads existing GL by `id` — throws `ResourceNotFoundException` if missing.
2. Fetches currencies and module type — validates existence.
3. Duplicate check: `existsByGlNameIgnoreCaseAndGlNumberAndModuleType_IdAndIdNot(name, number, moduleId, id)` — excludes current record.
4. Updates fields; resets `approvalStatus = PENDING`, `reason = null`, `verifiedBy = null`, `status = false`.
5. **Branch handling** (if `reconType = BRANCH` and `branchIds` provided): fetches branches by IDs, adds this GL to each branch's `glMaintenances` collection if not already present.
6. Sets `updatedBy`, saves entity.
7. Logs `AuditEventType.UPDATE / SUCCESS`.

> Any edit to an approved GL resets it to PENDING and `status = false`, removing it from active reconciliation until re-approved.

---

## DELETE `/api/v1/gl-maintenance/{id}` — Delete GL account {#delete}

**Path param:** `id` (Long)

**Success response:** `200 OK` (void)

**Business logic:**
1. Validates GL exists — throws `ResourceNotFoundException` if not.
2. Logs `AuditEventType.DELETE / SUCCESS`.
3. Calls `repository.deleteById(id)` — **hard delete**; the row is permanently removed.

> Note: The entity has a `deletedBy` field and the search query `searchActiveApproved` filters on `deletedBy IS NULL`, suggesting a soft-delete pattern was considered. However, the current service implementation calls `deleteById`, which is a hard delete. The `deletedBy` field is not set before deletion.

---

## GET `/api/v1/gl-maintenance` — Get all (non-paginated) {#get-all}

Returns all GL accounts as a list (no pagination). Intended for internal use and dropdowns.

**Success response:** `200 OK` — `List<GlMaintenanceDTO>`

---

## GET `/api/v1/gl-maintenance/paginated` — Get all (paginated) {#get-all-paginated}

**Query parameters:**

| Param | Type | Default |
|---|---|---|
| `page` | int | `0` |
| `size` | int | `10` |
| `sortBy` | String | `"id"` |
| `direction` | String | `"asc"` |

**Success response:** `200 OK` — `ApiResponse<PagedResponse<GlMaintenanceDTO>>`

---

## GET `/api/v1/gl-maintenance/search` — Search {#search}

**Query parameters:**

| Param | Type | Required | Default |
|---|---|---|---|
| `searchValue` | String | Yes | — |
| `activeOnly` | Boolean | No | `true` |
| `page` | int | No | `0` |
| `size` | int | No | `10` |
| `sortBy` | String | No | `"id"` |
| `direction` | String | No | `"asc"` |

**Behaviour:**

- `activeOnly = true`: searches only approved active GLs. JPQL: filters `deletedBy IS NULL`, `status = true`, `approvalStatus = APPROVED`, searches `glName`, `glNumber`, `statementAccountNumber`, `moduleType.moduleName`.
- `activeOnly = false`: searches all GLs. JPQL: searches `glName`, `glNumber`, `statementAccountNumber` only (no module name, no status filter).

---

## GET `/api/v1/gl-maintenance/{id}` — Get by ID {#get-by-id}

**Path param:** `id` (Long)

**Success response:** `200 OK` — `GlMaintenanceDTO`

**Error response:** `404` via `ResourceNotFoundException` if not found.

`mapToDTO` additionally calls `reconBranchesRepository.findBranchIdsByGlId(id)` to populate `branchIds` in the response.

---

## GET `/api/v1/gl-maintenance/approval-status/{approvalStatus}` — Filter by approval status {#by-approval-status}

**Path param:** `approvalStatus` — one of `PENDING`, `APPROVED`, `REJECTED` (case-sensitive validation in service).

**Query parameters:** `page`, `size`, `sortBy`, `direction`

**Success response:** `200 OK` — paginated `ApiResponse<PagedResponse<GlMaintenanceDTO>>`

This is the primary endpoint used by the GL Maintenance list page tabs.

---

## GET `/api/v1/gl-maintenance/status/{status}` — Filter by active status {#by-status}

**Path param:** `status` (Boolean)

**Success response:** `200 OK` — `List<GlMaintenanceDTO>`

Returns all GL accounts with `status = true` or `status = false`.

---

## GET `/api/v1/gl-maintenance/module-type/{moduleTypeId}` — Active GLs by module {#by-module-type}

**Path param:** `moduleTypeId` (Long)

**Success response:** `200 OK` — `List<GlMaintenanceDTO>`

Returns only active (`status = true`) GL accounts under the given module type, with currencies eager-loaded via JPQL `LEFT JOIN FETCH`.

---

## GET `/api/v1/gl-maintenance/module-type/{moduleTypeId}/has-variance-charge-flag` — Variance charge flag check {#variance-flag}

**Path param:** `moduleTypeId` (Long)

**Success response:** `200 OK` — `Boolean`

Returns `true` if at least one active GL under the module type has `flagVarianceAsCharge = true`. Used by the posting/variance engine to determine whether to apply charge posting logic.

---

## POST `/api/v1/gl-maintenance/approve/{id}` — Approve GL account {#approve}

**Path param:** `id` (Long)

**Success response:** `200 OK` — `GlMaintenanceDTO`

**Business logic:**
1. Loads GL by `id` — throws `ResourceNotFoundException` if not found.
2. Validates `approvalStatus == PENDING` — only pending GLs can be approved.
3. **Maker-checker enforcement:** `verifiedBy ≠ requestedBy` — throws `MakerCheckerFailException` if the approver is the same user who submitted.
4. Sets `approvalStatus = APPROVED`, `status = true`, `verifiedBy`, `updatedBy`.
5. Saves entity.
6. Logs `AuditEventType.APPROVE / SUCCESS`.

---

## POST `/api/v1/gl-maintenance/reject/{id}` — Reject GL account {#reject}

**Path param:** `id` (Long)  
**Query param:** `reason` (String, required)

**Success response:** `200 OK` — `GlMaintenanceDTO`

**Business logic:**
1. Validates `reason` is not null/blank.
2. Loads GL — throws `ResourceNotFoundException` if not found.
3. Validates `approvalStatus == PENDING`.
4. **Maker-checker:** verifier ≠ requester.
5. Sets `approvalStatus = REJECTED`, `reason`, `verifiedBy`, `updatedBy`, `status = false`.
6. Logs `AuditEventType.REJECT / SUCCESS`.

---

## GET `/api/v1/gl-maintenance/download-template` — Excel template {#download-template}

**Success response:** `200 OK` — Excel file (`.xlsx`)  
`Content-Disposition: attachment; filename=gl_maintenance_template.xlsx`

Returns a pre-formatted Excel template with column headers, data validation dropdowns, and sample rows for bulk GL account creation.

---

## POST `/api/v1/gl-maintenance/bulk-import` — Bulk import {#bulk-import}

**Request:** `multipart/form-data`, param name: `file`

**Success response:** `200 OK` — `ExcelImportResponse` with success count and error list.

Parses the uploaded Excel file row by row. Each valid row calls the same create logic as the single `POST /api/v1/gl-maintenance` endpoint — duplicate checks apply, all bulk-imported GLs enter PENDING status.

---

## Repository queries {#repository}

**Interface:** `GlMaintenanceRepository extends JpaRepository<GlMaintenance, Long>`

| Method | JPQL / notes |
|---|---|
| `findByStatus(Boolean)` | Derived query |
| `findByApprovalStatus(ApprovalStatus, Pageable)` | Derived query |
| `existsByGlNameIgnoreCaseAndGlNumberAndModuleType_Id(name, number, moduleTypeId)` | Duplicate check on create |
| `existsByGlNameIgnoreCaseAndGlNumberAndModuleType_IdAndIdNot(name, number, moduleTypeId, id)` | Duplicate check on update |
| `existsActiveGlWithFlagVarianceAsChargeUnderModuleType(moduleTypeId)` | `COUNT(g) > 0 WHERE moduleType.id = :id AND status = true AND flagVarianceAsCharge = true` |
| `search(keyword, Pageable)` | `glName LIKE`, `glNumber LIKE`, `statementAccountNumber LIKE` |
| `searchActiveApproved(keyword, status, active, Pageable)` | Adds `deletedBy IS NULL`, `status = :status`, `approvalStatus = :approvalStatus`, includes `moduleType.moduleName LIKE` |
| `findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId)` | `LEFT JOIN FETCH currencies WHERE moduleType.id = :id AND status = true` |
| `findActiveReconciliationGlIdsManagedUnderModuleType(moduleTypeId)` | Returns `List<Long>` of IDs |
| `findActiveGlIdsByModuleTypeIds(List<Long>)` | `moduleType.id IN :ids AND status = true` |
| `findActiveGlsByModuleTypeIds(List<Long>)` | `LEFT JOIN FETCH moduleType` |
| `findReconTypeByGlMaintenanceId(id)` | `SELECT gl.moduleType.reconType FROM GlMaintenance gl WHERE gl.id = :id` |
| `findGlIdsUnderGivenReconType(reconType)` | `moduleType.reconType = :reconType AND moduleType.status = true AND status = true` |

---

## Audit logging {#audit}

All mutating operations and reads call `AuditTrailProvider.log(...)`:
- **Resource:** `"GL_MAINTENANCE_CONFIGURATIONS"` (or similar)
- **Event types:** `CREATE`, `UPDATE`, `DELETE`, `READ`, `APPROVE`, `REJECT`
- **Status:** `SUCCESS` (errors thrown as exceptions before logging)
- **Actor:** `getFullNameOrEmail()` — looks up authenticated user by email, returns `firstName lastName` or email fallback.

---

## Frontend service calls {#frontend}

Angular service: `ConfigshandlerService`  
Base URL field: `glmaintenance_url = environment.apiUrl + "/api/v1/gl-maintenance"`

| Service method | HTTP call |
|---|---|
| `getAllGlMaintenances()` | `GET /api/v1/gl-maintenance` |
| `getGLAccountsByApprovalStatus(status, page, size, sortBy, dir)` | `GET /api/v1/gl-maintenance/approval-status/{status}` |
| `searchAllGlmaintenance({page, size, sortBy, direction, searchValue})` | `GET /api/v1/gl-maintenance/search` |
| `getGLAccountById(id)` | `GET /api/v1/gl-maintenance/{id}` |
| `createGLAccount(payload)` | `POST /api/v1/gl-maintenance` |
| `updateGLAccount(id, payload)` | `PUT /api/v1/gl-maintenance/{id}` |
| `approveGLAccount(id)` | `POST /api/v1/gl-maintenance/approve/{id}` |
| `rejectGLAccount(id, reason)` | `POST /api/v1/gl-maintenance/reject/{id}?reason={reason}` |
| `downloadGLAccountTemplate()` | `GET /api/v1/gl-maintenance/download-template` |
| `uploadGLAccountsBulk(formData)` | `POST /api/v1/gl-maintenance/bulk-import` |
| `exportGlConfiguration(id)` | `GET /api/v1/module-export/gl/{id}` |
| `importGlConfiguration(moduleTypeId, payload)` | `POST /api/v1/module-export/gl/import?moduleTypeId={id}` |
| `getFileConfigurationByGlId(glId)` | `GET /api/v1/file-config/gl/{glId}` (file configs service) |

---

## Known edge cases {#edge-cases}

1. **DELETE is a hard delete:** `DELETE /api/v1/gl-maintenance/{id}` calls `repository.deleteById(id)` — the row is permanently removed. The entity has a `deletedBy` field and some search queries filter on `deletedBy IS NULL`, but `deletedBy` is never populated before deletion. Do not rely on `deletedBy` as a soft-delete indicator.

2. **Maker-checker is identity-based on `requestedBy` string:** The system compares `verifiedBy` (the approver's name/email) against the stored `requestedBy` string. If user display names change between submission and approval, the check may pass or fail incorrectly.

3. **Edit resets approval to PENDING:** Any update — even changing a non-material field — resets `approvalStatus = PENDING` and `status = false`, removing the GL from active reconciliation until re-approved.

4. **Statement account number conditionally enabled on UI only:** The backend accepts `statementAccountNumber` on any create or update regardless of the module type flags. The UI-only conditional disabling means direct API calls can populate this field on GLs where the module type does not use combined files.

5. **Branch association is additive on update:** On update, branches are added to the GL but not removed. If a branch was previously associated and is omitted from the updated `branchIds`, it is not disassociated. There is no branch-removal path in the current update logic.

6. **Non-paginated GET all:** `GET /api/v1/gl-maintenance` returns all GL accounts without pagination. For large deployments this may produce large payloads — use `/paginated` or `/approval-status/{status}` endpoints for list views.

7. **Unique constraint scope:** The unique constraint on (gl_number, gl_name, module_type_id) means the same GL number and name can exist under different module types. This is intentional but may be surprising when searching across the full list.
