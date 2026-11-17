---
module: System Configurations
feature: Manual Balances
doc_type: technical
doc_id: manual-balances-technical
version: 1
last_updated: 2026-08-12
---

# Manual Balances — Technical Reference

> System Configurations > Primary > Manual Balances

## Entity data model {#entity}

**Entity class:** `GLBalance`
**Table:** `gl_balance`
**Package:** `co.ke.emtechhousee.emtr.Utils.GLBalances.Model`

| Field | Java Type | Column | Constraints / Annotations |
|---|---|---|---|
| id | Long | id | @Id, @GeneratedValue(IDENTITY) |
| glAccount | String | glAccount | — |
| fileConfig | FileConfig | file_config_id | @ManyToOne(LAZY), nullable |
| glMaintenance | GlMaintenance | gl_maintenance_id | @ManyToOne(LAZY), NOT NULL |
| moduleType | ModuleType | module_type_id | @ManyToOne(LAZY), NOT NULL |
| currency | Currency | currency_id | @ManyToOne(LAZY), nullable |
| branch | ReconBranches | branch_id | @ManyToOne(LAZY), nullable |
| openingBalance | Double | openingBalance | nullable |
| closingBalance | Double | closingBalance | nullable |
| sourceType | SourceType | sourceType | @Enumerated(STRING), VARCHAR(50) |
| fileType | String | fileType | — |
| tag | String | balance_tag | — |
| reconDate | Date | reconDate | — |
| session | ModuleSession | session_id | @ManyToOne(LAZY), nullable |
| customSource | String | customSource | — |
| manuallyInserted | Boolean | manuallyInserted | @Builder.Default = false |
| status | Boolean | status | @Builder.Default = false (false = inactive, true = approved/active) |
| approvalStatus | ApprovalStatus | approvalStatus | @Enumerated(STRING), @Builder.Default = PENDING |
| createdAt | LocalDateTime | createdAt | @CreationTimestamp, NOT NULL, updatable=false |
| updatedAt | LocalDateTime | updatedAt | @UpdateTimestamp |
| settled | Boolean | settled | @Builder.Default = false |
| createdBy | String | createdBy | — |
| updatedBy | String | updatedBy | — |
| deletedBy | String | deletedBy | — |
| requestedBy | String | requestedBy | — |
| reason | String | reason | Rejection reason |
| verifiedBy | String | verifiedBy | Checker name set on approve/reject |

**Database indexes:**
- `idx_gl_balance_lookup` on `(glAccount, reconDate, sourceType, session_id)`
- `idx_gl_balance_manual_lookup` on `(manuallyInserted, reconDate)`
- `idx_gl_balance_custom_source` on `(customSource)`

**Actor fields summary:**

| Field | Set when |
|---|---|
| createdBy | Create |
| requestedBy | Create |
| updatedBy | Edit, Approve, Reject |
| verifiedBy | Approve, Reject |
| reason | Reject |
| deletedBy | Delete (then hard-deleted) |

---

## Enums {#enums}

### ApprovalStatus (inner enum of GLBalance)

| Value | Meaning |
|---|---|
| PENDING | Awaiting checker action |
| APPROVED | Approved by checker; balance is active |
| REJECTED | Rejected by checker; balance is inactive |

### SourceType (shared enum — `co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType`)

Full enum values: `SOURCE`, `BRIDGE`, `DESTINATION`, `OTHER`, `SETTLEMENT`, `COMMISSION`, `SUMMARY`, `SWEEPING_SUMMARY`, `REVENUE_COLLECTION`, `CUSTOM_REPORT`, `TAX_CODES`, `PRN_BREAKDOWN`.

The Manual Balances UI exposes only `SOURCE`, `DESTINATION`, and `OTHER` in the source type dropdown.

---

## Request DTO {#request-dto}

**Class:** `ManualBalanceRequestDTO`

| Field | Type | Validation |
|---|---|---|
| glMaintenanceId | Long | @NotNull |
| reconDate | String | @NotBlank |
| sourceType | SourceType | @NotNull |
| openingBalance | Double | nullable |
| closingBalance | Double | nullable |
| sessionId | Long | nullable |
| customSource | String | nullable; required in service when sourceType = OTHER |
| fileTag | String | nullable |
| branchId | Long | nullable |
| currencyId | Long | nullable |

Service-layer rule: at least one of `openingBalance` or `closingBalance` must be non-null.

---

## Response DTO {#response-dto}

**Class:** `ManualBalanceResponseDTO`

| Field | Type |
|---|---|
| id | Long |
| glAccount | String |
| glMaintenanceId | Long |
| glName | String |
| moduleTypeId | Long |
| moduleName | String |
| openingBalance | Double |
| closingBalance | Double |
| sourceType | SourceType |
| reconDate | String |
| sessionId | Long |
| sessionName | String |
| branchId | Long |
| branchName | String |
| currencyId | Long |
| currencyName | String |
| customSource | String |
| fileTag | String |
| manuallyInserted | Boolean |
| status | Boolean |
| approvalStatus | ApprovalStatus |
| createdBy | String |
| verifiedBy | String |
| reason | String |

---

## POST /api/v1/gl-balances/manual — Create manual balance {#create}

**Method:** POST
**Path:** `/api/v1/gl-balances/manual`
**Request body:** `ManualBalanceRequestDTO` (@Valid)
**Response:** `EntityResponse<ManualBalanceResponseDTO>` — HTTP 200

**Service logic:**
1. Resolves `GlMaintenance` from `glMaintenanceId`.
2. Derives `moduleType`, `glAccount`, `branch`, `currency`, `session`, and `fileConfig` from the request.
3. Calls `findExistingForManualSource` to check for a duplicate — throws `DuplicateEntryException` if one exists.
4. Sets `manuallyInserted = true`, `approvalStatus = PENDING`, `status = false`.
5. Sets `createdBy` and `requestedBy` from the authenticated user (full name or email).
6. Persists and returns the response DTO.
7. Logs: resource `SYSTEM_MODULES.GL_BALANCE`, event `CREATE`, status `SUCCESS`.

---

## PUT /api/v1/gl-balances/{id} — Update manual balance {#update}

**Method:** PUT
**Path:** `/api/v1/gl-balances/{id}`
**Path param:** `id` (Long)
**Request body:** `ManualBalanceRequestDTO` (@Valid)
**Response:** `ApiResponse<ManualBalanceResponseDTO>` — HTTP 200

**Service logic:**
1. Loads existing `GLBalance` by id (must have `manuallyInserted = true`).
2. Checks for a duplicate excluding the current record.
3. Updates all fields from the request DTO.
4. **Resets approval workflow:** `approvalStatus = PENDING`, `reason = null`, `verifiedBy = null`, `status = false`.
5. Sets `updatedBy` from the authenticated user.
6. Persists and returns the response DTO.
7. Logs: resource `SYSTEM_MODULES.GL_BALANCE`, event `UPDATE`, status `SUCCESS`.

---

## DELETE /api/v1/gl-balances/{id} — Delete manual balance {#delete}

**Method:** DELETE
**Path:** `/api/v1/gl-balances/{id}`
**Path param:** `id` (Long)
**Response:** `ApiResponse<Void>` — HTTP 200

**Service logic:**
1. Loads `GLBalance` by id (must have `manuallyInserted = true`).
2. Sets `deletedBy` from authenticated user.
3. Calls `glBalanceRepository.delete(balance)` — **hard delete**.

No audit log entry for delete.

---

## GET /api/v1/gl-balances/ — List all manual balances (paginated) {#list-all}

**Method:** GET
**Path:** `/api/v1/gl-balances/`
**Query params:** `page` (default 0), `size` (default 10), `sortBy` (default `id`), `direction` (default `DESC`)
**Response:** `ApiResponse<PagedResponse<ManualBalanceResponseDTO>>` — HTTP 200

Returns all manually inserted balances regardless of approval status. Used internally; the frontend primarily uses the approval-status endpoint.

---

## GET /api/v1/gl-balances/approval-status/{approvalStatus} — Filter by approval status {#list-by-status}

**Method:** GET
**Path:** `/api/v1/gl-balances/approval-status/{approvalStatus}`
**Path param:** `approvalStatus` (PENDING | APPROVED | REJECTED)
**Query params:** `moduleTypeId` (optional Long), `search` (optional String), `page`, `size`, `sortBy`, `direction`
**Response:** `ApiResponse<PagedResponse<ManualBalanceResponseDTO>>` — HTTP 200

**JPQL filter covers:** GL account (partial), GL name (partial), module name (partial) — all case-insensitive.

This is the primary list endpoint used by the Angular list component (one call per tab).

---

## GET /api/v1/gl-balances/{id} — Get by ID {#get-by-id}

**Method:** GET
**Path:** `/api/v1/gl-balances/{id}`
**Path param:** `id` (Long)
**Response:** `ApiResponse<ManualBalanceResponseDTO>` — HTTP 200

Loads balance by id (must have `manuallyInserted = true`). Used by the view detail page.

---

## POST /api/v1/gl-balances/approve/{id} — Approve a balance {#approve}

**Method:** POST
**Path:** `/api/v1/gl-balances/approve/{id}`
**Path param:** `id` (Long)
**Request body:** empty object `{}`
**Response:** `ApiResponse<ManualBalanceResponseDTO>` — HTTP 200

**Service logic:**
1. Loads balance (must have `manuallyInserted = true`).
2. Validates `approvalStatus = PENDING`; throws error if not.
3. Sets `approvalStatus = APPROVED`, `status = true`, `verifiedBy = getFullNameOrEmail()`, `updatedBy = getFullNameOrEmail()`.
4. Persists and returns response DTO.

No explicit AuditTrailProvider call; change is tracked via `updatedAt` and `verifiedBy`.

---

## POST /api/v1/gl-balances/reject/{id} — Reject a balance {#reject}

**Method:** POST
**Path:** `/api/v1/gl-balances/reject/{id}`
**Path param:** `id` (Long)
**Query param:** `reason` (String, required)
**Response:** `ApiResponse<ManualBalanceResponseDTO>` — HTTP 200

**Service logic:**
1. Validates `reason` is not blank; throws `IllegalArgumentException` if blank.
2. Loads balance (must have `manuallyInserted = true`).
3. Validates `approvalStatus = PENDING`; throws error if not.
4. Sets `approvalStatus = REJECTED`, `reason = reason.trim()`, `verifiedBy = getFullNameOrEmail()`, `updatedBy = getFullNameOrEmail()`, `status = false`.
5. Persists and returns response DTO.

---

## POST /api/v1/gl-balances/manual/bulk-approve — Bulk approve {#bulk-approve}

**Method:** POST
**Path:** `/api/v1/gl-balances/manual/bulk-approve`
**Request body:** `ManualBalanceBulkApproveRequest` (@Valid) — `{ ids: Long[] }`
**Response:** `ApiResponse<ManualBalanceBulkActionResult>` — HTTP 200

Calls `approveManualBalance` for each id via a functional lambda (`processBulkManualBalanceAction`). Failures per record are collected and returned without aborting the batch.

**Response shape:** `{ succeeded: int, failed: int, failures: [{ id, reason }] }`

---

## POST /api/v1/gl-balances/manual/bulk-reject — Bulk reject {#bulk-reject}

**Method:** POST
**Path:** `/api/v1/gl-balances/manual/bulk-reject`
**Request body:** `ManualBalanceBulkRejectRequest` (@Valid) — `{ ids: Long[], reason: String }`
**Response:** `ApiResponse<ManualBalanceBulkActionResult>` — HTTP 200

Validates `reason` is not blank before processing. Uses the same functional batch processor as bulk approve. All records in the batch share the same rejection reason.

---

## POST /api/v1/gl-balances/manual/bulk-upload — Bulk upload from Excel {#bulk-upload}

**Method:** POST
**Path:** `/api/v1/gl-balances/manual/bulk-upload`
**Consumes:** `multipart/form-data`
**Params:** `file` (MultipartFile), `moduleTypeId` (Long), `glMaintenanceId` (Long), `saveToDb` (boolean)
**Response:** `ApiResponse<ManualBalanceUploadSummary>` — HTTP 200

**Processing logic:**
1. Reads Excel workbook from the uploaded file.
2. Validates required column headers: `recon date` / `date`, `source type` / `source`.
3. Validates that the GL belongs to the given module type.
4. For each data row:
   - Parses `reconDate` supporting formats: `yyyy-MM-dd`, `dd/MM/yyyy`, `dd-MMM-yyyy`, and others.
   - Validates `sourceType` against the `SourceType` enum.
   - Validates `branch`, `currency`, `session` values if provided.
   - Calls `findExistingForManualSource` — if a matching record already exists, the row is skipped.
   - If `saveToDb = true`, persists; if false, validates only (preview mode).
5. Sets `manuallyInserted = true`, `approvalStatus = PENDING`, `status = false`, `createdBy` from the authenticated user.
6. Returns a summary with total rows, saved count, skipped count, and any row-level error messages.

---

## GET /api/v1/gl-balances/manual/bulk-upload/template — Download upload template {#bulk-upload-template}

**Method:** GET
**Path:** `/api/v1/gl-balances/manual/bulk-upload/template`
**Response:** `byte[]` with `Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`, `Content-Disposition: attachment; filename=manual_balances_template.xlsx`

Returns a pre-formatted Excel file with all expected column headers.

---

## Approval workflow state machine {#approval-workflow}

```
          CREATE / EDIT
               │
               ▼
           [PENDING]
          /         \
      APPROVE       REJECT (reason required)
         │               │
         ▼               ▼
     [APPROVED]      [REJECTED]
         │               │
         └───── EDIT ────┘
                  │
                  ▼
             [PENDING]   ← re-approval required
```

- Only `PENDING` records can be approved or rejected.
- Editing any record (regardless of status) resets it to `PENDING`.
- `status = true` only when `approvalStatus = APPROVED`.

---

## Duplicate detection logic {#duplicate-detection}

Service method: `findExistingForManualSource`

**When `sourceType = OTHER`:**
- Normalises `customSource` by removing all spaces and lowercasing.
- JPQL uses `LOWER(REPLACE(g.customSource, ' ', ''))` for comparison.
- Also matches on `glAccount`, `sourceType`, and optionally `branch`, `currency`.

**When `sourceType != OTHER`:**
- Matches on `glAccount` + `sourceType`.
- If `branchId` provided: adds branch filter.
- If `branchId` + `currencyId` provided: adds both filters.

This means two records for the same GL and source type but different branches are permitted. Two records for the same GL and `OTHER` source type with the same custom name (ignoring spacing/case) are rejected.

---

## Repository query catalogue {#repository}

**File:** `co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository`

| Method | Purpose |
|---|---|
| `findByManuallyInsertedTrue(Pageable)` | All manual balances, paginated |
| `findByManuallyInsertedTrueAndApprovalStatusFiltered(approvalStatus, moduleTypeId, search, Pageable)` | Primary list query: filter by status, optional module, optional search (glAccount, glName, moduleName) |
| `findByIdAndManuallyInsertedTrue(Long)` | Single record lookup by id |
| `findFirstByGlAccountAndSourceType(glAccount, sourceType)` | Exact match for duplicate check |
| `findByGlAccountAndSourceTypeAndNormalizedCustomSource(glAccount, sourceType, customSource)` | Normalised custom source lookup |
| `findByGlAccountAndReconDateAndSourceTypeAndNormalizedCustomSourceAndSessionIsNull(...)` | Date + custom source, no session |
| `findByGlAccountAndReconDateAndSourceTypeAndNormalizedCustomSourceAndSession(...)` | Date + custom source + session |
| `findByGlAccountAndSourceTypeAndBranchAndNormalizedCustomSource(...)` | Branch-scoped custom source |
| `findByGlAccountAndSourceTypeAndBranchAndCurrencyAndNormalizedCustomSource(...)` | Branch + currency + custom source |
| `findFirstByGlAccountAndSourceTypeAndBranch(...)` | Duplicate check with branch |
| `findFirstByGlAccountAndSourceTypeAndBranchAndCurrency(...)` | Duplicate check with branch + currency |
| `findByGlMaintenance_IdAndReconDateAndSourceType(...)` | GL + date + source, no session (used by engine) |
| `findByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(...)` | GL + date + source + session |
| `findAllByGlMaintenance_IdAndReconDateAndSourceType(...)` | All matching for file tag comparison |
| `findAllByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(...)` | All matching with session |
| `findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranch_IdAndCurrency_IdAndSession_Id(...)` | Exact match with all identifiers |
| `findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranch_IdAndCurrency_IdAndSessionIsNull(...)` | Exact match without session |

---

## Audit logging {#audit}

**Provider:** `AuditTrailProvider.log(...)` injected into `GlBalanceService`.

| Event | Resource | Event Type | Status | Message pattern |
|---|---|---|---|---|
| Create | `SYSTEM_MODULES.GL_BALANCE` | `CREATE` | `SUCCESS` | `"Balance added successfully for gl{glAccount}recon date{reconDate}source type{sourceType}"` |
| Update | `SYSTEM_MODULES.GL_BALANCE` | `UPDATE` | `SUCCESS` | `"Balance updated successfully for gl{glAccount}recon date{reconDate}source type{sourceType}"` |
| Approve | — | — | — | No AuditTrailProvider call; tracked via `verifiedBy` + `updatedAt` |
| Reject | — | — | — | No AuditTrailProvider call; tracked via `verifiedBy`, `reason` + `updatedAt` |
| Delete | — | — | — | No AuditTrailProvider call |

---

## Edge cases {#edge-cases}

1. **Hard delete despite `deletedBy` field.** The service sets `deletedBy` then immediately calls `repository.delete(balance)`. The field value is lost. This looks like a soft-delete pattern was intended but not completed.

2. **`manuallyInserted` flag gates all service operations.** Every service method (update, approve, reject, delete, get) loads the record with `findByIdAndManuallyInsertedTrue`. If the record exists but was engine-inserted (`manuallyInserted = false`), a 404 is returned. This prevents the manual-balance API from touching engine-generated balances.

3. **Approval resets on any edit.** `updateManualBalance` always sets `approvalStatus = PENDING`, `status = false`, clearing `reason` and `verifiedBy`. An approved balance edited even slightly must go through the approval workflow again.

4. **Duplicate detection is service-layer only.** There is no database unique constraint enforcing one balance per `(glAccount, reconDate, sourceType, customSource, branch, currency, session)`. Concurrent creates could theoretically bypass the check.

5. **Custom source normalisation is asymmetric.** On write, `customSource` is stored as-is (original casing/spacing). On read, the JPQL query normalises both sides with `LOWER(REPLACE(..., ' ', ''))`. A search for `"My Source"` matches `"mysource"`, `"MY SOURCE"`, etc.

6. **`status` field dual meaning.** `status = false` means either PENDING or REJECTED. `status = true` means APPROVED. The `approvalStatus` enum is the authoritative state; `status` is a derived boolean used by the reconciliation engine.

7. **Bulk upload preview mode.** When `saveToDb = false`, the service validates all rows and returns a summary but does not persist anything. This allows callers to preview what would be imported before committing.

8. **Angular UI limits SourceType to three values.** The backend `SourceType` enum has 12 values but the add/edit form only exposes SOURCE, DESTINATION, OTHER. Bulk upload reads whatever is in the file and validates against the full enum, so a bulk upload can create records with SourceType values the UI cannot set manually.

9. **`APPROVE_MANUAL_BALANCE` and `REJECT_MANUAL_BALANCE` permissions.** Defined in sidebar routing and Angular permission guards. The backend controller has no `@PreAuthorize` — security is enforced by the HTTP filter layer (`GeneralHttpFilters`).

10. **Bulk action partial failure.** `processBulkManualBalanceAction` does not use a single transaction for the batch. Each record is processed independently. A failure on one record (e.g., already approved) does not roll back records already processed.
