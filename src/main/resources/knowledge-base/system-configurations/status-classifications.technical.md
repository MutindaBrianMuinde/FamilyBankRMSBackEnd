---
module: System Configurations
feature: Status Classifications
doc_type: technical
doc_id: status-classifications-technical
version: 1
last_updated: 2026-08-12
---

# Status Classifications — Technical Reference

> System Configurations > Primary > Status Classifications

## Entity data model — ReconStatus {#entity}

**Entity class:** `ReconStatus`
**Table:** `recon_statuses`
**Package:** `co.ke.emtechhousee.emtr.ReconStatusConfig.Model`

| Field | Java Type | Column | Nullable | Constraints / Annotations |
|---|---|---|---|---|
| id | Long | id | NO | @Id, @GeneratedValue(IDENTITY) |
| statusName | String | status_name | NO | @Column(nullable=false) |
| reason | String | reason | NO | @Column(nullable=false) |
| priority | Integer | priority | NO | @Column(nullable=false) |
| isCarriedForward | Boolean | is_carried_forward | YES | @Column(columnDefinition="BOOLEAN DEFAULT false") |
| hasManualMatching | Boolean | has_manual_matching | YES | @Column(columnDefinition="BOOLEAN DEFAULT false") |
| isUsedToProcessOtherStatuses | Boolean | is_used_to_process_other_statuses | YES | @Column(columnDefinition="BOOLEAN DEFAULT false") |
| status | ActivationStatus | status | YES | @Enumerated(STRING); default PENDING_ACTIVATION |
| prevStatus | ActivationStatus | prev_status | YES | @Enumerated(STRING); prior state, saved before transitions |
| isActive | Boolean | is_active | YES | @Column(columnDefinition="BOOLEAN DEFAULT false") |
| moduleType | ModuleType | module_type_id | NO | @ManyToOne(LAZY), @JoinColumn(nullable=false) |
| conditions | List\<StatusCondition\> | — | YES | @OneToMany(mappedBy="reconStatus", cascade=ALL, orphanRemoval=true), @OrderBy("sequenceOrder ASC") |
| createdAt | LocalDateTime | created_at | NO | @CreatedDate, @Column(updatable=false) |
| createdBy | String | created_by | NO | @CreatedBy, @Column(updatable=false) |
| updatedAt | LocalDateTime | updated_at | YES | @LastModifiedDate |
| updatedBy | String | updated_by | YES | @LastModifiedBy |
| deletedAt | LocalDateTime | deleted_at | YES | Set on soft delete |
| deletedBy | String | deleted_by | YES | Set on soft delete |
| restoredAt | LocalDateTime | restored_at | YES | Set on restore |
| restoredBy | String | restored_by | YES | Set on restore |
| markedForDeletionAt | LocalDateTime | marked_for_deletion_at | YES | Set when PENDING_DELETION |
| markedForDeletionBy | String | marked_for_deletion_by | YES | Set when PENDING_DELETION |
| markedForRestorationAt | LocalDateTime | marked_for_restoration_at | YES | Set when PENDING_RESTORATION |
| markedForRestorationBy | String | marked_for_restoration_by | YES | Set when PENDING_RESTORATION |
| reviewedAt | LocalDateTime | reviewed_at | YES | Set on approve/reject |
| reviewedBy | String | reviewed_by | YES | Checker username |
| reviewReason | String | review_reason | YES | Approve/reject reason |
| requestedBy | String | requested_by | YES | Maker username |

**Transient helpers:**
- `getModuleName()` — derives from `moduleType.moduleName`
- `getModuleTypeId()` — derives from `moduleType.id`
- `addCondition(StatusCondition)` — sets bidirectional relationship
- `removeCondition(StatusCondition)` — nullifies parent reference

**State-transition methods on the entity:**

| Method | Effect |
|---|---|
| `markPendingDeactivation(username)` | status → PENDING_DEACTIVATION; prevStatus = current |
| `markDeactivated(username)` | status → INACTIVE; isActive = false |
| `markPendingRestoration(username)` | status → PENDING_RESTORATION; prevStatus = current |
| `markRestored(username)` | status → ACTIVE; isActive = true |
| `markActivated(username)` | status → ACTIVE; isActive = true |
| `markRejected(username)` | status → REJECTED; isActive = false |
| `markPendingDeletion(username)` | status → PENDING_DELETION; prevStatus = current |

---

## Entity data model — StatusCondition {#condition-entity}

**Entity class:** `StatusCondition`
**Table:** `status_conditions`

| Field | Java Type | Column | Nullable | Constraints / Annotations |
|---|---|---|---|---|
| id | Long | id | NO | @Id, @GeneratedValue(IDENTITY) |
| reconStatus | ReconStatus | recon_status_id | NO | @ManyToOne(LAZY), @JoinColumn(nullable=false) |
| sequenceOrder | Integer | sequence_order | NO | @Column(nullable=false) |
| operationType | OperationType | operation_type | NO | @Enumerated(STRING), @Column(length=50, nullable=false) |
| conditionCategory | ConditionCategory | rule_category | NO | @Enumerated(STRING), @Column(length=50, nullable=false) |
| fieldA | String | field_a | NO | @Column(nullable=false) |
| operator | String | operator | NO | @Column(nullable=false) |
| fieldB | String | field_b | YES | — |
| literalValue | String | literal_value | YES | — |
| cachedPattern | Pattern | — | YES | @Transient; lazy-loaded from `operator` for REGEX_PATTERN_MATCH |

---

## Enums {#enums}

### ActivationStatus

| Value | Meaning |
|---|---|
| PENDING_ACTIVATION | New record awaiting first-time approval |
| PENDING_DEACTIVATION | Active record awaiting approval to go inactive |
| PENDING_RESTORATION | Inactive record awaiting approval to go active |
| PENDING_DELETION | Record awaiting approval to be permanently deleted |
| ACTIVE | Live and used by the reconciliation engine |
| INACTIVE | Deactivated; not used by engine |
| REJECTED | Approval request was rejected |

### OperationType (embedded in `ReconStatus`)

`AMOUNT_DIFF`, `DATE_COMPARISON`, `NUMERIC_COMPARISON`, `REGEX_PATTERN_MATCH`, `TEXT_CONTAINS`, `TEXT_EQUALS`, `TEXT_NOT_EQUALS`, `TEXT_PREFIX`, `TEXT_SUFFIX`

### ConditionCategory (embedded in `ReconStatus`)

`SOURCE`, `DESTINATION`, `SOURCE_VS_SOURCE`, `DESTINATION_VS_DESTINATION`, `SOURCE_VS_DESTINATION`

### ReviewAction

`Approve`, `Reject`

---

## Request DTOs {#request-dto}

### ReconStatusDTO

| Field | Type | Validation |
|---|---|---|
| id | Long | nullable (absent on create) |
| statusName | String | @NotBlank |
| reason | String | @NotBlank |
| priority | Integer | @NotNull |
| isCarriedForward | Boolean | default false |
| hasManualMatching | Boolean | default false |
| isUsedToProcessOtherStatuses | Boolean | default false |
| moduleTypeId | Long | @NotNull |
| conditions | List\<StatusConditionDTO\> | @NotEmpty, @Valid |

### StatusConditionDTO

| Field | Type | Validation |
|---|---|---|
| id | Long | nullable |
| sequenceOrder | Integer | @NotNull |
| operationType | OperationType | @NotNull |
| conditionCategory | ConditionCategory | @NotNull |
| fieldA | String | @NotBlank |
| operator | String | nullable |
| fieldB | String | nullable |
| literalValue | String | nullable |

### ReviewRequestDTO

| Field | Type | Validation |
|---|---|---|
| id | Long | @NotNull |
| moduleTypeId | Long | @NotNull |
| action | ReviewAction | @NotNull |
| reason | String | nullable (required for Reject in service) |

---

## POST /api/v1/recon-status-config/ — Create status classification {#create}

**Method:** POST
**Path:** `/api/v1/recon-status-config/`
**Request body:** `ReconStatusDTO` (@Valid)
**Response:** `EntityResponse<?>` — HTTP 200

**Service logic:**
1. Resolves and validates `ModuleType` from `moduleTypeId`.
2. Builds `ReconStatus` with `status = PENDING_ACTIVATION`, `isActive = false`.
3. Sets `requestedBy` and `createdBy` from the authenticated user.
4. Adds all `StatusCondition` children via `addCondition`.
5. Persists and logs audit event `CREATE`.

---

## PUT /api/v1/recon-status-config/update — Update status classification {#update}

**Method:** PUT
**Path:** `/api/v1/recon-status-config/update`
**Request body:** `ReconStatusDTO` (@Valid, must include `id`)
**Response:** `EntityResponse<?>` — HTTP 200

**Service logic:**
1. Loads existing `ReconStatus` by `id`.
2. Updates all scalar fields.
3. Supports module type change (updates FK reference).
4. Manages conditions: adds new (id absent), updates existing (id present), orphan-removes absent.
5. Sets `requestedBy` and resets to `PENDING_ACTIVATION` (awaiting re-approval).
6. Logs audit event `UPDATE`.

---

## PUT /api/v1/recon-status-config/review — Approve or reject {#review}

**Method:** PUT
**Path:** `/api/v1/recon-status-config/review`
**Request body:** `ReviewRequestDTO` (@Valid)
**Response:** `EntityResponse<?>` — HTTP 200

**State transitions on Approve:**

| Current status | After approve |
|---|---|
| PENDING_ACTIVATION | ACTIVE |
| PENDING_DEACTIVATION | INACTIVE |
| PENDING_RESTORATION | ACTIVE |
| PENDING_DELETION | Hard deleted |

**State transitions on Reject:**

| Current status | After reject |
|---|---|
| PENDING_ACTIVATION | REJECTED |
| PENDING_DEACTIVATION | Reverts to `prevStatus` (ACTIVE) |
| PENDING_RESTORATION | Reverts to `prevStatus` (INACTIVE) |
| PENDING_DELETION | Reverts to `prevStatus` |

**Maker-checker constraint:** If the authenticated user matches `requestedBy`, the service throws an error. Creators cannot approve their own requests.

**Audit events logged:** `ACTIVATE`, `DEACTIVATE`, `DELETE`, `REJECT` (depending on transition).

---

## GET /api/v1/recon-status-config/all — List all (paginated) {#list-all}

**Method:** GET
**Path:** `/api/v1/recon-status-config/all`
**Query params:** `page`, `size`, `sortBy`, `direction`, `status` (optional ActivationStatus)
**Response:** `EntityResponse<Map<String, Object>>` — HTTP 200

Returns paginated list of all status classifications, optionally filtered by `status`. Each record includes eager-loaded conditions.

---

## GET /api/v1/recon-status-config/id/{id} — Get by ID {#get-by-id}

**Method:** GET
**Path:** `/api/v1/recon-status-config/id/{id}`
**Path param:** `id` (Long)
**Response:** `EntityResponse<ReconStatus>` — HTTP 200

Returns the full record including all conditions, loaded with JOIN FETCH to avoid N+1.

---

## GET /api/v1/recon-status-config/fetch-by-module-type — Filter by module type {#by-module}

**Method:** GET
**Path:** `/api/v1/recon-status-config/fetch-by-module-type`
**Query params:** `moduleTypeId` (Long), `status` (optional ActivationStatus), `page`, `size`, `sortBy`, `direction`
**Response:** `EntityResponse<Map<String, Object>>` — HTTP 200

Returns paginated results scoped to a single module type, with optional status filter.

---

## GET /api/v1/recon-status-config/search — Search {#search}

**Method:** GET
**Path:** `/api/v1/recon-status-config/search`
**Query params:** `searchValue` (String), `page`, `size`, `status` (optional)
**Response:** `EntityResponse<Map<String, Object>>` — HTTP 200

**JPQL search covers:** statusName, reason, priority (as string), createdBy, updatedBy, deletedBy, restoredBy, moduleName, fieldA, fieldB, literalValue, operator, operationType, conditionCategory, sequenceOrder — all case-insensitive partial match.

---

## PUT /api/v1/recon-status-config/soft-delete — Deactivate (request) {#soft-delete}

**Method:** PUT
**Path:** `/api/v1/recon-status-config/soft-delete`
**Query params:** `id` (Long), `moduleTypeId` (Long)
**Response:** `EntityResponse<?>` — HTTP 200

Sets `status = PENDING_DEACTIVATION` (saves prevStatus first). Record moves to Pending tab. Requires checker approval to become INACTIVE.

Logs audit event `DEACTIVATE`.

---

## PUT /api/v1/recon-status-config/restore — Restore (request) {#restore}

**Method:** PUT
**Path:** `/api/v1/recon-status-config/restore`
**Query params:** `id` (Long), `moduleTypeId` (Long)
**Response:** `EntityResponse<?>` — HTTP 200

Sets `status = PENDING_RESTORATION`. Record moves to Pending tab. Requires checker approval to become ACTIVE again.

Logs audit event `UPDATE`.

---

## DELETE /api/v1/recon-status-config/permanent-delete — Permanent delete {#delete}

**Method:** DELETE
**Path:** `/api/v1/recon-status-config/permanent-delete`
**Query params:** `id` (Long), `moduleTypeId` (Long)
**Response:** `EntityResponse<?>` — HTTP 200

Behaviour depends on context:
- For records in REJECTED or INACTIVE state: hard-deletes immediately (no approval required).
- For ACTIVE records: sets `status = PENDING_DELETION`; checker approval via `/review` performs the actual hard delete.

Logs audit event `DELETE`.

---

## Approval workflow state machine {#state-machine}

```
   CREATE / EDIT
        │
        ▼
  PENDING_ACTIVATION
       / \
  Approve  Reject
      │        │
      ▼        ▼
   ACTIVE   REJECTED ──── Delete ──→ (hard delete)
      │
  ┌───┴──────────────────────────┐
  │ Deactivate          Delete   │
  ▼                        ▼
PENDING_DEACTIVATION   PENDING_DELETION
       / \                    / \
  Approve  Reject        Approve  Reject
      │        │              │        │
      ▼        ▼              ▼        ▼
  INACTIVE  ACTIVE      (hard delete) prevStatus
      │
  ┌───┘
  │ Restore
  ▼
PENDING_RESTORATION
       / \
  Approve  Reject
      │        │
      ▼        ▼
   ACTIVE   INACTIVE
```

`prevStatus` is saved before every PENDING_* transition so that a rejection can restore the prior state.

---

## Repository query catalogue {#repository}

**File:** `co.ke.emtechhousee.emtr.ReconStatusConfig.Repo.ReconStatusRepo`

All queries use `JOIN FETCH` on `conditions` and `moduleType` to prevent N+1.

| Method | Purpose |
|---|---|
| `findAllReconStatuses(Pageable)` | All records, paginated |
| `findAllReconStatuses(Pageable, status)` | Filtered by ActivationStatus |
| `findByModuleType(Pageable, moduleTypeId)` | By module type |
| `findByModuleType(Pageable, moduleTypeId, status)` | By module type + status |
| `findActiveReconStatuses(moduleTypeId)` | Only ACTIVE, ordered by priority ASC (used by engine) |
| `findActiveReconStatusNamesByModuleTypeId(moduleTypeId)` | Status names only, ACTIVE (for dropdowns) |
| `findReconStatusesToBeCarriedForward(moduleTypeId)` | ACTIVE + isCarriedForward=true |
| `findManualMatchingStatusesByModuleTypeId(moduleTypeId)` | ACTIVE + hasManualMatching=true |
| `findByIdWithDetails(id)` | Single record with conditions eagerly fetched |
| `search(Pageable, searchValue, status)` | Full-text search across 13+ fields |
| `findStatusIdByStatusNameAndModuleTypeIdAndConditionCategory(...)` | Optional lookup by name + module + category |

---

## Audit logging {#audit}

**Provider:** `AuditTrailProvider.log(resourceName, eventType, eventStatus, previousValue, details)`

**Resource name:** `"RECON_STATUS_CONFIG"`

| Event | Trigger |
|---|---|
| `CREATE` | New status created |
| `UPDATE` | Status or conditions edited |
| `ACTIVATE` | Approved (PENDING_ACTIVATION → ACTIVE) |
| `DEACTIVATE` | Deactivation requested or approved |
| `DELETE` | Deletion requested or approved |
| `REJECT` | Approval rejected |

Timestamps are also auto-managed by Spring Data Auditing (`@CreatedDate`, `@LastModifiedDate`, `@CreatedBy`, `@LastModifiedBy`) and manual fields (`reviewedAt`, `reviewedBy`, `deletedAt`, etc.).

---

## Edge cases {#edge-cases}

1. **Maker-checker strictly enforced.** `reviewReconStatus` compares `requestedBy` against the current authenticated user. If they match, the approve/reject is rejected. There is no bypass path.

2. **`prevStatus` enables rejection rollback.** Before every PENDING_* transition, the entity saves `prevStatus = status`. On reject, the service restores `status = prevStatus`. This means rejecting a PENDING_DEACTIVATION returns the record to ACTIVE, and rejecting a PENDING_RESTORATION returns it to INACTIVE.

3. **PENDING_DELETION requires approval for ACTIVE records; not for INACTIVE/REJECTED.** The `/permanent-delete` endpoint behaves differently based on the record's current `status`. ACTIVE records are moved to PENDING_DELETION and must be approved. INACTIVE or REJECTED records are hard-deleted immediately.

4. **Conditions use orphan removal.** On update, conditions present in the DTO but without an `id` are inserted; those with an `id` are updated; those absent from the DTO are deleted by the `orphanRemoval=true` JPA setting. This is the same sync pattern used in Matching Configurations.

5. **`cachedPattern` transient field.** `StatusCondition` caches the compiled `java.util.regex.Pattern` in a `@Transient` field. The pattern is derived from the `operator` column value (for REGEX_PATTERN_MATCH type). This cache is only valid for the lifetime of the JVM session holding the entity instance.

6. **Draft auto-save (client-side).** The add/edit form saves a draft to `localStorage` with 1000 ms debounce. The draft key is specific to create mode only. Drafts persist across browser sessions until manually cleared or replaced.

7. **Search covers conditions table fields.** The JPQL search query joins to `status_conditions` and checks `fieldA`, `fieldB`, `literalValue`, `operator`, `operationType`, `conditionCategory`, and `sequenceOrder` — so a search for a column name returns the parent status classification.

8. **No unique database constraint on `(statusName, moduleTypeId)`.** Duplicate name+module combinations are prevented only at the service layer. Concurrent creates could bypass the check.

9. **`APPROVE_STATUS_CLASSIFICATION` permission gates approve/reject.** The backend controller has no `@PreAuthorize` annotations; security is enforced at the HTTP filter layer (`GeneralHttpFilters`). The Angular UI gates the Approve/Reject buttons with the `APPROVE_STATUS_CLASSIFICATION` permission.

10. **Engine queries by `moduleTypeId` + `isActive = true`.** `findActiveReconStatuses` is the read path for the reconciliation engine. Only records with `status = ACTIVE` and `isActive = true` are visible to the engine. A record in PENDING_ACTIVATION state, even if previously approved, is not returned.
