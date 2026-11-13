---
module: System Configurations
feature: Matching Configurations
doc_type: technical
doc_id: matching-configurations-technical
version: 1
last_updated: 2026-08-12
---

# Matching Configurations — Technical Documentation

> Backend module: `co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs`  
> Base URL: `/api/v1/matching-configs`

## Overview {#overview}

`MatchingConfig` is a composite aggregate with four child collections: `MatchingRuleConfig` (each containing `MatchCondition` children), `TransactionPairIdentifier`, `DuplicateKeysIdentifier`, and `ChargeIdentifier`. The `MatchingConfig` entity uses `@MapsId` against `ModuleType`, so the two share the same primary key — there is exactly one `MatchingConfig` per `ModuleType`. All child relationships use `CascadeType.ALL` and `orphanRemoval=true`. Deletion is a **soft delete** — `deletedBy` is set and all repository queries filter by `deletedBy IS NULL`.

---

## Data Model — MatchingConfig {#data-model}

**Entity:** `MatchingConfig`  
**Table:** `matching_config`

| Column | Java type | JPA / Constraint | Notes |
|---|---|---|---|
| `id` | `Long` | `@Id`, `@MapsId` | Shared PK with `ModuleType` (no separate sequence) |
| `module_type_id` | `Long` (FK) | `@OneToOne(LAZY)`, `@MapsId`, `@JoinColumn(nullable=false)` | One-to-one with `ModuleType`; unique by design |
| `matchingConfigName` | `String` | `@Column(nullable=false)` | Config display name |
| `status` | `Boolean` | `@Column(nullable=false)`, default `true` | Active / Inactive |
| `createdAt` | `LocalDateTime` | `@CreationTimestamp` | Auto-set |
| `updatedAt` | `LocalDateTime` | `@UpdateTimestamp` | Auto-set |
| `createdBy` | `String` | `@Column(nullable=false)` | Authenticated user |
| `updatedBy` | `String` | Nullable | Set on update |
| `deletedBy` | `String` | Nullable | Set on soft delete |

**Child relationships:**

| Relationship | Type | Cascade | Notes |
|---|---|---|---|
| `matchingRuleConfigs` | `List<MatchingRuleConfig>` | `ALL`, `orphanRemoval=true` | Many rules per config |
| `transactionPairIdentifiers` | `List<TransactionPairIdentifier>` | `ALL`, `orphanRemoval=true` | Many pairs per config |
| `duplicateKeysIdentifier` | `DuplicateKeysIdentifier` | `ALL`, `orphanRemoval=true` | One-to-one |
| `chargeIdentifiers` | `List<ChargeIdentifier>` | `ALL`, `orphanRemoval=true` | Many charges per config |

---

## Data Model — MatchingRuleConfig {#data-model-rule}

**Entity:** `MatchingRuleConfig`  
**Table:** `matching_rule_config`

| Column | Java type | JPA / Constraint | Notes |
|---|---|---|---|
| `id` | `Long` | `@Id`, `@GeneratedValue(IDENTITY)` | PK |
| `matching_config_id` | `Long` (FK) | `@ManyToOne(LAZY)`, `@JoinColumn(nullable=false)` | Parent config |
| `matchingRuleName` | `String` | `@Column(nullable=false)` | Rule display name |
| `sourceColumn` | `String` | Nullable | Source-side column name |
| `destinationColumn` | `String` | Nullable | Destination-side column name |
| `operator` | `Operator` enum | `@Enumerated(STRING)` | See enum table |
| `value` | `String` | Nullable | Literal comparison value |
| `pairGroup` | `Integer` | Nullable | Grouping key |
| `tolerance` | `BigDecimal` | Nullable | Numeric tolerance |
| `priority` | `Integer` | Nullable | Execution order (lower = first) |
| `status` | `Boolean` | default `true` | |
| `createdAt` | `LocalDateTime` | `@CreationTimestamp`, `updatable=false` | |
| `updatedAt` | `LocalDateTime` | `@UpdateTimestamp` | |
| `createdBy` | `String` | `@Column(nullable=false)` | |
| `updatedBy` | `String` | Nullable | |
| `deletedBy` | `String` | Nullable | Soft delete marker |

**Child:**  
`matchConditions` → `List<MatchCondition>` (`@OneToMany(cascade=ALL, FetchType.LAZY)`)

---

## Data Model — MatchCondition {#data-model-condition}

**Entity:** `MatchCondition`  
**Table:** `match_condition`

| Column | Java type | JPA / Constraint | Notes |
|---|---|---|---|
| `id` | `Long` | `@Id`, `@GeneratedValue(IDENTITY)` | PK |
| `matching_rule_config_id` | `Long` (FK) | `@ManyToOne(LAZY)`, `@JoinColumn(nullable=false)` | Parent rule |
| `appliedTo` | `SourceType` enum | `@Enumerated(STRING)` | `SOURCE` or `DESTINATION` |
| `applyToSpecificColumn` | `Boolean` | default `false` | Whether condition targets a specific column |
| `columnName` | `String` | Nullable | Required when `applyToSpecificColumn = true` |
| `operator` | `MatchConditionOperator` enum | `@Enumerated(STRING)`, `@Column(nullable=false)` | See enum table |
| `conditionValue` | `String` | Nullable | Required for all operators except `IS_EMPTY` |
| `logicalOperator` | `LogicalOperator` enum | `@Enumerated(STRING)`, Nullable | Required for `sequenceOrder > 0` |
| `sequenceOrder` | `Integer` | `@Column(nullable=false)` | Zero-based; controls evaluation order |
| `status` | `Boolean` | default `true` | |
| `createdAt` | `LocalDateTime` | `@CreationTimestamp` | |
| `updatedAt` | `LocalDateTime` | `@UpdateTimestamp` | |
| `createdBy` | `String` | `@Column(nullable=false)` | |
| `updatedBy` | `String` | Nullable | |

---

## Data Model — TransactionPairIdentifier {#data-model-pair}

**Entity:** `TransactionPairIdentifier`  
**Table:** `transaction_pair_identifier`

| Column | Java type | JPA / Constraint | Notes |
|---|---|---|---|
| `id` | `Long` | `@Id`, `@GeneratedValue(IDENTITY)` | PK |
| `matching_config_id` | `Long` (FK) | `@ManyToOne(LAZY)`, `@JoinColumn(nullable=false)` | Parent config |
| `sourceColumn` | `String` | Nullable | |
| `destinationColumn` | `String` | Nullable | |
| `operator` | `Operator` enum | `@Enumerated(STRING)` | |
| `value` | `String` | Nullable | |
| `pairGroup` | `Integer` | Nullable | |
| `status` | `Boolean` | default `true` | |
| `createdAt` | `LocalDateTime` | `@CreationTimestamp` | |
| `updatedAt` | `LocalDateTime` | `@UpdateTimestamp` | |
| `createdBy` | `String` | `@Column(nullable=false)` | |
| `updatedBy` | `String` | Nullable | |
| `deletedBy` | `String` | Nullable | |

---

## Data Model — DuplicateKeysIdentifier {#data-model-dupkey}

**Entity:** `DuplicateKeysIdentifier`  
**Table:** `duplicate_keys_identifiers`  
Source/destination columns stored in separate collection tables: `duplicate_keys_source_columns`, `duplicate_keys_dest_columns`

| Column | Java type | JPA / Constraint | Notes |
|---|---|---|---|
| `id` | `Long` | `@Id`, `@MapsId` | Shared PK with `MatchingConfig` |
| `matching_config_id` | `Long` (FK) | `@OneToOne(LAZY)`, `@MapsId`, `@JoinColumn(nullable=false)` | Parent config |
| `sourceColumns` | `List<String>` | `@ElementCollection(LAZY)`, `@CollectionTable` | Column names from source file |
| `destinationColumns` | `List<String>` | `@ElementCollection(LAZY)`, `@CollectionTable` | Column names from destination file |
| `status` | `Boolean` | default `true` | |
| `createdAt` / `updatedAt` / `createdBy` / `updatedBy` / `deletedBy` | standard | standard | |

---

## Data Model — ChargeIdentifier {#data-model-charge}

**Entity:** `ChargeIdentifier`  
**Table:** `charge_identifier`

| Column | Java type | JPA / Constraint | Notes |
|---|---|---|---|
| `id` | `Long` | `@Id`, `@GeneratedValue(IDENTITY)` | PK |
| `module_type_id` | `Long` (FK) | `@ManyToOne(LAZY, optional=false)` | Parent module |
| `gl_maintenance_id` | `Long` (FK) | `@ManyToOne(LAZY, optional=false)` | Target GL account |
| `matching_config_id` | `Long` (FK) | `@ManyToOne(LAZY)`, `@JoinColumn(nullable=false)` | Parent config |
| `sourceType` | `SourceType` enum | `@Enumerated(STRING)` | `SOURCE` or `DESTINATION` |
| `identificationType` | `ChargeIdentificationType` enum | `@Enumerated(STRING)`, Nullable | `COLUMN_MATCH` or `GROUP_AMOUNT` |
| `conditions` | `String` | `@Column(columnDefinition=TEXT, nullable=false)` | JSON-encoded conditions object |
| `createdBy` / `createdAt` / `updatedBy` / `updatedAt` | standard | standard | |

**conditions JSON shape:**
- `COLUMN_MATCH`: `{ "column": "...", "operator": "...", "value": "..." }`
- `GROUP_AMOUNT`: `{ "column": "..." }`

---

## Enums {#enums}

**Operator** (rules and pair identifiers):

| Value | Frontend label |
|---|---|
| `EQUALS` | Equals |
| `NOT_EQUALS` | Not Equals |
| `CONTAINS` | Contains |
| `NOT_CONTAINS` | Not Contains |
| `EMPTY` | Empty |
| `NOT_EMPTY` | Not Empty |
| `MATCH_REGEX` | Matches Regex |
| `NOT_MATCH_REGEX` | Not Matches Regex |

> When `ModuleType.hasManyToManyMatching = true`, the UI restricts pair identifier operators to `EQUALS`, `CONTAINS`, and `MATCH_REGEX`.

**MatchConditionOperator:**  
`STARTS_WITH`, `ENDS_WITH`, `CONTAINS`, `EQUALS`, `MATCHES_REGEX`, `IS_EMPTY`, `LENGTH_GREATER_THAN`, `LENGTH_LESS_THAN`, `LENGTH_EQUALS`

**LogicalOperator:** `AND`, `OR`

**ChargeIdentificationType:** `COLUMN_MATCH`, `GROUP_AMOUNT`

**SourceType** (conditions / charges): `SOURCE`, `DESTINATION`

---

## Request DTOs {#dto}

**MatchingConfigCreateRequest:**

| Field | Type | Notes |
|---|---|---|
| `matchingConfigName` | `String` | Required |
| `moduleTypeId` | `Long` | Required; must be unique (no existing active config) |
| `rules` | `List<MatchingRuleConfigRequestDto>` | Each rule may contain `List<MatchConditionRequestDto>` |
| `pairIdentifiers` | `List<TransactionPairIdentifierRequest>` | |
| `duplicateKeys` | `DuplicateKeysRequestDTO` | Contains `sourceColumns[]`, `destinationColumns[]` |
| `chargeIdentifiers` | `List<ChargeIdentifierRequestDTO>` | Each references `glMaintenanceId` |

**MatchingConfigUpdateRequest:** same structure; rules/pairs/charges carry an `id` field for existing records (null = new). Records absent from the update list are orphan-removed.

---

## POST `/api/v1/matching-configs` — Create {#create}

**Request body:** `MatchingConfigCreateRequest` (JSON)

**Success response:** `200 OK` — `MatchingConfigResponseDto`

**Business logic:**
1. Checks `existsByModuleTypeIdAndDeletedByIsNull(moduleTypeId)` — throws `ResourceValidationException` if a config already exists for this module.
2. Loads `ModuleType` by ID — throws `ResourceNotFoundException` if missing.
3. Creates `MatchingConfig` with `createdBy` from authenticated principal.
4. Processes rules: for each rule, creates `MatchingRuleConfig` with its `MatchCondition` list (sorted by `sequenceOrder`); validates condition sequence rules (see edge cases).
5. Processes pair identifiers.
6. Processes duplicate keys.
7. Processes charge identifiers: validates each `glMaintenanceId` exists; stores `conditions` as a JSON string.
8. Single `save()` — cascades to all children.
9. Logs audit: resource `"Matching Configs"`, event `CREATE`, status `SUCCESS`.

---

## PUT `/api/v1/matching-configs/{id}` — Update {#update}

**Path param:** `id` (Long)  
**Request body:** `MatchingConfigUpdateRequest`

**Success response:** `200 OK` — `MatchingConfigResponseDto`

**Business logic (sync pattern):**
1. Loads existing `MatchingConfig`; throws `ResourceNotFoundException` if missing.
2. Updates `matchingConfigName` and `status`.
3. **Rules sync:**
   - Records with `id = null` → new rules created with `createdBy`.
   - Records with `id` present → existing rules updated; `matchConditions` synced via `syncConditions()` (same new/existing/removed logic).
   - Rules in the existing DB list but absent from the request → removed by orphan removal.
4. **Pair identifiers sync:** same pattern as rules; no nested conditions.
5. **Duplicate keys:** replaced entirely (create or update on the `@OneToOne`).
6. **Charge identifiers sync:** same add/update/remove pattern.
7. Sets `updatedBy` and `updatedAt`.
8. Single `save()`.
9. Logs audit: event `UPDATE`.

---

## DELETE `/api/v1/matching-configs/{id}` — Soft delete {#delete}

**Path param:** `id` (Long)

**Success response:** `204 No Content`

Sets `deletedBy` on the `MatchingConfig` entity. Child records are NOT individually soft-deleted — they remain in the database but are unreachable because the parent is filtered out by `deletedBy IS NULL` queries.

Logs audit: event `DELETE`.

---

## GET `/api/v1/matching-configs` — Get all (paginated) {#get-all}

**Query params:** `page`, `size`, `sortBy`, `direction`

**Repository call:** `findByDeletedByIsNull(pageable)`

**Success response:** `200 OK` — `ApiResponse<PagedResponse<MatchingConfigResponseDto>>`

---

## GET `/api/v1/matching-configs/search` — Search {#search}

**Query params:** `searchValue`, `page`, `size`, `sortBy`, `direction`

**JPQL (case-insensitive, soft-delete aware):**
```sql
SELECT mc FROM MatchingConfig mc
LEFT JOIN mc.moduleType m
WHERE mc.deletedBy IS NULL
AND (
  LOWER(mc.matchingConfigName)  LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(m.moduleName)           LIKE LOWER(CONCAT('%', :keyword, '%'))
)
```

Logs audit: event `READ`.

---

## GET `/api/v1/matching-configs/{id}` — Get by ID {#get-by-id}

**Repository call:** `findByIdAndNotDeleted(id)` — soft-delete-aware; eagerly loads all child collections.

**Error:** `404 ResourceNotFoundException` if not found or deleted.

---

## GET `/api/v1/matching-configs/status/{status}` — Get by status {#get-by-status}

**Path param:** `status` (Boolean)

**Success response:** `200 OK` — `List<MatchingConfigResponseDto>`

---

## GET `/api/v1/matching-configs/module-type/{moduleTypeId}` — Get by module type {#get-by-module}

**Path param:** `moduleTypeId` (Long)

**Repository call:** `findByModuleType_id(moduleTypeId)` — `LEFT JOIN FETCH` to eager-load duplicate key collections.

**Success response:** `200 OK` — `List<MatchingConfigResponseDto>`

---

## Repository queries {#repository}

**MatchingConfigRepository** (`extends JpaRepository<MatchingConfig, Long>`)

| Method | Purpose |
|---|---|
| `findByDeletedByIsNull(Pageable)` | Paginated list — excludes soft-deleted |
| `findByIdAndNotDeleted(Long)` | Get by ID, soft-delete aware |
| `search(String keyword, Pageable)` | 2-field LIKE search — name + module name |
| `existsByModuleTypeIdAndDeletedByIsNull(Long)` | Uniqueness check per module type |
| `findByModuleTypeId(Long)` | List by module type |
| `findByModuleTypeIdAndStatus(Long, Boolean)` | List by module type + status |
| `findByModuleType_id(Long)` | With `LEFT JOIN FETCH` for duplicate key columns |
| `findByStatus(Boolean)` | List by active/inactive |
| `findByIdAndStatus(Long, Boolean)` | Single by ID + status |
| `existsByMatchingConfigName(String)` | Name existence check |
| `existsByMatchingConfigNameAndModuleTypeId(String, Long)` | Name + module uniqueness |

**MatchingRuleConfigRepository** (`extends JpaRepository<MatchingRuleConfig, Long>`)

| Method | Purpose |
|---|---|
| `findByMatchingConfigId(Long)` | Rules for a config |
| `findByMatchingConfigIdOrderByPriorityAsc(Long)` | Rules ordered by priority |
| `findActiveRulesByModuleTypeOrderByPriorityAsc(Long)` | Active rules for module type, `JOIN FETCH` conditions, ordered by priority then ID |
| `findByDeletedByIsNull(Pageable)` | Paginated active rules |
| `findByIdAndNotDeleted(Long)` | Soft-delete-aware single lookup |
| `search(String, Pageable)` | Search by rule name, config name, priority |

---

## Condition validation rules {#condition-validation}

These constraints are enforced in the service layer on both create and update:

1. First condition (`sequenceOrder = 0`) **must not** have a `logicalOperator`.
2. Every subsequent condition **must** have a `logicalOperator` (`AND` or `OR`).
3. No two conditions in the same rule can share the same `sequenceOrder`.
4. If `applyToSpecificColumn = true`, `columnName` is required.
5. If `operator ≠ IS_EMPTY`, `conditionValue` is required.
6. `LENGTH_GREATER_THAN`, `LENGTH_LESS_THAN`, `LENGTH_EQUALS` require `conditionValue` to be parseable as an integer.

---

## Audit logging {#audit}

All mutating and read operations call `AuditTrailProvider.log(...)` with:
- **Resource:** `"Matching Configs"`
- **Event type:** `CREATE`, `READ` (search + getAll), `UPDATE`, `DELETE`
- **Status:** `SUCCESS`
- **Details map:** config name on create; keyword on search; id on update/delete.
- **Actor:** authenticated user full name or email.

---

## Frontend service calls {#frontend}

**Angular service:** `MatchingConfigurationsService` (dedicated service, **not** `ConfigshandlerService`)  
**File:** `matching-configurations.service.ts`

| Service method | HTTP call |
|---|---|
| `getAll()` | `GET /api/v1/matching-configs?page=0&size=1000&sortBy=id&direction=desc` |
| `search(params)` | `GET /api/v1/matching-configs/search?searchValue=&...` |
| `getById(id)` | `GET /api/v1/matching-configs/{id}` |
| `create(data)` | `POST /api/v1/matching-configs` |
| `update(id, data)` | `PUT /api/v1/matching-configs/{id}` |
| `delete(id)` | `DELETE /api/v1/matching-configs/{id}` |

Calls to related resources use `ConfigshandlerService`:
- Module types → `GET /api/v1/module-type/getAll`
- Columns → `GET /api/v1/columns`
- GL Maintenance → `GET /api/v1/gl-maintenance/paginated`

---

## Known edge cases {#edge-cases}

1. **`@MapsId` on MatchingConfig:** The `MatchingConfig` primary key equals the `ModuleType` primary key — no separate ID sequence is used. This means `MatchingConfig.id = ModuleType.id`. Likewise, `DuplicateKeysIdentifier.id = MatchingConfig.id`.

2. **One config per module type (service-layer only):** The uniqueness constraint is enforced via `existsByModuleTypeIdAndDeletedByIsNull` — a soft-deleted config frees the module type for a new one. There is no database unique index on `module_type_id`; concurrent creates could bypass this check.

3. **Orphan removal on update replaces children:** During update, any rule/pair/charge absent from the request list is deleted by orphan removal. Callers must send the full list of desired children — partial updates are not supported.

4. **ChargeIdentifier `conditions` stored as a JSON string:** The `conditions` column is a TEXT field containing a serialised JSON object. It is not a relational structure and is not validated by JPA. Schema evolution of the conditions format requires manual migration.

5. **Soft delete does not cascade to children:** Setting `deletedBy` on `MatchingConfig` hides it from JPA queries but does not update child `MatchingRuleConfig`, `TransactionPairIdentifier`, or `ChargeIdentifier` rows. These children remain in the database with no `deletedBy` set.

6. **Draft stored in browser localStorage:** The 5-step wizard auto-saves a draft under key `"matching_config_draft"` with a 1-second debounce. Drafts are only restored in **create** mode — editing an existing config does not load the draft. The draft is not cleared on session logout; it persists until explicitly cleared or the form is submitted.

7. **`getAll()` fetches up to 1,000 records:** The Angular service calls `/api/v1/matching-configs?size=1000` for the list view, not the paginated endpoint. On systems with many configs this produces large payloads.

8. **APPROVE/REJECT permissions exist with no backend workflow:** `APPROVE_MATCHING_CONFIGURATION` and `REJECT_MATCHING_CONFIGURATION` are defined in both frontend permissions and backend `PermissionDefaults`. No approval workflow is implemented — configurations go active immediately on creation.
