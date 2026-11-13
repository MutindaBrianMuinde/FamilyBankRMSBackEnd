---
module: System Configurations
feature: Global File Reader
doc_type: technical
doc_id: global-file-reader-technical
version: 1
last_updated: 2026-08-12
---

# Global File Reader — Technical Reference

> System Configurations > Primary > Global File Reader

## Entity hierarchy {#hierarchy}

Global File Reader uses a four-level entity hierarchy. Each level uses `orphanRemoval = true` so deleting a parent cascades to all descendants.

```
GFRProductConfig  (one per GL + FileConfig combination)
└── GFRReconTypeConfig  (one per management type)
    └── GFRFiletypeConfig  (core parsing config + FK owner of all sub-configs)
        ├── GFRFileColumnConfig[]      (column mappings)
        ├── GFRFileValueBinding[]      (static value bindings)
        ├── LineFilterRule[]           (line include/exclude rules)
        ├── AmountAdjustment[]         (amount adjustment rules)
        ├── GFRTrantypeFilter          (@OneToOne via @MapsId)
        ├── ReferencePipeline          (@OneToOne via @MapsId)
        │   └── ReferenceRule[]
        └── BalanceConfig              (@OneToOne via @MapsId)
            ├── openingBalanceRule     (@OneToOne)
            └── closingBalanceRule     (@OneToOne)
```

---

## Entity: GFRProductConfig {#entity-product}

**Table:** `gfr_products_config`
**Package:** `co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model`

| Field | Type | Column | Constraints |
|---|---|---|---|
| id | Long | id | @Id, @GeneratedValue(IDENTITY) |
| glMaintenanceId | Long | gl_maintenance_id | NOT NULL |
| fileConfigId | Long | file_config_id | NOT NULL |
| sessionId | Long | session_id | nullable |
| moduleTypeId | Long | module_type_id | nullable |
| configName | String | config_name | NOT NULL |
| createdAt | Date | created_at | NOT NULL |
| createdBy | String | created_by | NOT NULL |
| updatedAt | Date | updated_at | nullable |
| updatedBy | String | updated_by | nullable |
| reconTypes | List\<GFRReconTypeConfig\> | — | @OneToMany, CascadeType.ALL, FetchType.LAZY, orphanRemoval=true |

**Unique constraint (service-layer):** `(glMaintenanceId, fileConfigId)` — enforced via `existsByGlMaintenanceIdAndFileConfigId` before insert. No database-level unique index.

---

## Entity: GFRReconTypeConfig {#entity-recontype}

**Table:** `gfr_recontypes_config`

| Field | Type | Column | Constraints |
|---|---|---|---|
| id | Long | id | @Id, @GeneratedValue(IDENTITY) |
| glMaintenanceId | Long | gl_maintenance_id | NOT NULL |
| fileConfigId | Long | file_config_id | NOT NULL |
| configName | String | config_name | NOT NULL |
| mgtType | String | mgt_type | NOT NULL — "Reconciliation", "Settlement", or "Posting" |
| fileTypes | List\<GFRFiletypeConfig\> | — | @OneToMany, CascadeType.ALL, FetchType.LAZY, orphanRemoval=true |

---

## Entity: GFRFiletypeConfig {#entity-filetype}

**Table:** `gfr_filetypes_config`

| Field | Type | Column | Notes |
|---|---|---|---|
| id | Long | id | @Id, @GeneratedValue(IDENTITY) |
| glMaintenanceId | Long | gl_maintenance_id | — |
| fileConfigId | Long | file_config_id | — |
| configName | String | config_name | — |
| delimiter | String | delimiter | comma, pipe, tab, semicolon, or "Other" |
| customDelimiter | String | custom_delimiter | Used when delimiter = "Other" |
| skipLines | Integer | skip_lines | Header rows before data |
| sheetIndex | Integer | sheet_index | 0-based Excel sheet index |
| totalColumns | Integer | total_columns | Expected columns per row |
| amountFormat | String | amount_format | e.g., `###,##0.00` |
| parsingMethod | String | parsing_method | `delimited`, `fixed_width`, or `xml` |
| dataSheetIndexes | String | data_sheet_indexes | VARCHAR(500); CSV of sheet numbers (multi-sheet Excel) |
| recordPath | String | record_path | XML element path (e.g., `Document.BkToCstmrStmt.Stmt.Ntry`) |
| namespace | String | namespace | XML namespace URI |
| useNamespace | Boolean | use_namespace | Whether to use namespace-aware parsing |
| amountComputationEnabled | Boolean | amount_computation_enabled | DEFAULT FALSE |
| columns | List\<GFRFileColumnConfig\> | — | @OneToMany, CascadeType.ALL, FetchType.EAGER, orphanRemoval=true, @JsonManagedReference |
| fileValueBindings | List\<GFRFileValueBinding\> | — | @OneToMany, CascadeType.ALL, FetchType.EAGER, orphanRemoval=true |
| lineFilters | List\<LineFilterRule\> | — | @OneToMany, CascadeType.ALL, FetchType.EAGER, orphanRemoval=true |
| trantypeFilter | GFRTrantypeFilter | — | @OneToOne, CascadeType.ALL, FetchType.LAZY, orphanRemoval=true |
| referencePipeline | ReferencePipeline | — | @OneToOne, CascadeType.ALL, FetchType.LAZY, orphanRemoval=true |
| balanceConfig | BalanceConfig | — | @OneToOne, CascadeType.ALL, FetchType.LAZY, orphanRemoval=true |
| amountAdjustments | List\<AmountAdjustment\> | — | @OneToMany, CascadeType.ALL, FetchType.EAGER, orphanRemoval=true |

---

## Entity: GFRFileColumnConfig {#entity-column}

**Table:** `gfr_columns_config`

| Field | Type | Column | Notes |
|---|---|---|---|
| id | Long | id | @Id, @GeneratedValue(IDENTITY) |
| colName | String | col_name | System field name |
| colIndex | Integer | col_index | 0-based file column position |
| header | String | header | Display label |
| format | String | format | Date/number format pattern |
| mandatory | Boolean | mandatory | Row-level validation |
| type | String | type | Data type (text, number, date…) |
| startPosition | Integer | start_position | Fixed-width start character |
| endPosition | Integer | end_position | Fixed-width end character |
| advancedType | String | advanced_type | VARCHAR(255) DEFAULT NULL — `REGEX`, `BRIDGE`, or `COMPARISON` |
| regexPattern | String | regex_pattern | TEXT DEFAULT NULL |
| regexGroup | Integer | regex_group | Capture group index (default 0) |
| bridgeColumnName | String | bridge_column_name | VARCHAR(255) DEFAULT NULL |
| comparisonSourceColumnName | String | comparison_source_column_name | VARCHAR(255) DEFAULT NULL |
| comparisonBridgeColumnName | String | comparison_bridge_column_name | VARCHAR(255) DEFAULT NULL |
| xmlPath | String | xml_path | XPath expression |
| extractionType | String | extraction_type | `element`, `attribute`, or `mixed` |
| attributeName | String | attribute_name | For XML attribute extraction |
| defaultValue | String | default_value | Fallback when extraction fails |
| filetypeConfig | GFRFiletypeConfig | — | @ManyToOne(LAZY), @JsonBackReference |

---

## Entity: GFRTrantypeFilter {#entity-trantype}

**Table:** `gfr_trantype_filters`
**Key:** @MapsId → shared PK with `GFRFiletypeConfig`

| Field | Type | Column | Notes |
|---|---|---|---|
| id | Long | id | @Id, @MapsId |
| tranTypeIdentifier | String | tran_type_identifier | NOT NULL — `amount_columns`, `column`, `contains`, `starts_with`, `ends_with`, `regex` |
| tranTypeIdentifierValue | String | tran_type_identifier_value | Value for the identifier method |
| staticTranType | String | static_tran_type | Fallback transaction type |
| colName | String | col_name | Column name for debit/credit detection |
| debitIdentifier | String | debit_identifier | Legacy single debit identifier |
| creditIdentifier | String | credit_identifier | Legacy single credit identifier |
| debitIdentifiers | List\<String\> | — | @ElementCollection, @CollectionTable |
| creditIdentifiers | List\<String\> | — | @ElementCollection, @CollectionTable |
| debitIdentifierMethod | String | debit_identifier_method | VARCHAR(20) — per-side override of tranTypeIdentifier |
| creditIdentifierMethod | String | credit_identifier_method | VARCHAR(20) — per-side override |
| hasNegativeAmounts | Boolean | has_negative_amounts | DEFAULT FALSE |
| negativeAmountHandling | String | negative_amount_handling | VARCHAR(30) DEFAULT 'ignore' — `ignore`, `invert_type`, `negatives_as_debit`, `negatives_as_credit` |
| unmatchedTranType | String | unmatched_tran_type | VARCHAR(10) DEFAULT 'unknown' — `unknown`, `debit`, `credit` |
| filetypeConfig | GFRFiletypeConfig | — | @OneToOne, @JsonBackReference |

---

## Entity: LineFilterRule {#entity-linefilter}

**Table:** `gfr_line_filter_rules`

| Field | Type | Column | Notes |
|---|---|---|---|
| id | Long | id | @Id, @GeneratedValue(IDENTITY) |
| type | String | type | NOT NULL, VARCHAR(50) — see line filter types below |
| value | String | value | VARCHAR(500) — pattern or literal |
| enabled | Boolean | enabled | NOT NULL, DEFAULT TRUE |
| priority | Integer | priority | NOT NULL, DEFAULT 0 |
| regexFlags | String | regex_flags | VARCHAR(20) — `i`, `m`, `s` |
| captureGroup | Integer | capture_group | DEFAULT 0 |
| applyTo | String | apply_to | VARCHAR(20), DEFAULT 'entire_line' — `entire_line` or `column` |
| columnIndex | Integer | column_index | 0-based; used when applyTo='column' |
| negate | Boolean | negate | DEFAULT FALSE — invert match result |
| logicOperator | String | logic_operator | VARCHAR(10), DEFAULT 'AND' |
| groupId | String | group_id | VARCHAR(50) — for rule grouping |
| groupLogic | String | group_logic | VARCHAR(10) — AND/OR within group |
| action | String | action | VARCHAR(10), DEFAULT 'INCLUDE' — `INCLUDE` or `EXCLUDE` |
| caseSensitive | Boolean | case_sensitive | DEFAULT TRUE |
| description | String | description | VARCHAR(500) |
| filetypeConfig | GFRFiletypeConfig | — | @ManyToOne(LAZY), @JsonBackReference |

**Line filter type values:** `skip_header`, `skip_footer`, `starts_with`, `ends_with`, `contains`, `not_contains`, `equals`, `not_equals`, `matches`, `not_matches`, `is_empty`, `not_empty`, `length_greater`, `length_less`

---

## Entity: ReferencePipeline {#entity-pipeline}

**Table:** `reference_pipelines`
**Key:** @MapsId → shared PK with `GFRFiletypeConfig`

| Field | Type | Column | Notes |
|---|---|---|---|
| id | Long | id | @Id, @MapsId |
| globalFallback | String | global_fallback | Default reference if no rule matches |
| createdBy | String | created_by | VARCHAR(64) |
| createdAt | LocalDateTime | created_at | @CreationTimestamp, updatable=false |
| updatedBy | String | updated_by | VARCHAR(64) |
| updatedAt | LocalDateTime | updated_at | @UpdateTimestamp |
| rules | List\<ReferenceRule\> | — | @OneToMany(mappedBy="pipeline"), CascadeType.ALL, orphanRemoval=true, FetchType.LAZY, @OrderBy("priorityOrder ASC") |
| filetypeConfig | GFRFiletypeConfig | — | @OneToOne, @MapsId, @JsonBackReference |

---

## Entity: ReferenceRule {#entity-refrule}

**Table:** `reference_rules`

| Field | Type | Column | Notes |
|---|---|---|---|
| id | Long | id | @Id, @GeneratedValue(IDENTITY) |
| name | String | name | NOT NULL, VARCHAR(128) |
| fallbackValue | String | fallback_value | VARCHAR(128) |
| priorityOrder | Integer | priority_order | NOT NULL, DEFAULT 0 |
| type | RuleType | type | @Enumerated(STRING) |
| conditions | List\<RuleCondition\> | conditions | @Column(JSON), @JdbcTypeCode(JSON) |
| conditionLogic | ConditionLogic | condition_logic | @Enumerated(STRING), DEFAULT AND |
| colIndex | Integer | col_index | Source column |
| startPosition | Integer | start_position | — |
| endPosition | Integer | end_position | — |
| xmlPath | String | xml_path | VARCHAR(500) |
| attributeName | String | attribute_name | VARCHAR(100) |
| regex | String | regex | — |
| flags | String | flags | Regex flags |
| captureGroup | Integer | capture_group | DEFAULT 1 |
| substrStart | Integer | substr_start | SUBSTRING start |
| substrLen | Integer | substr_len | SUBSTRING length |
| trimResult | Boolean | trim_result | DEFAULT TRUE |
| cols | List\<Integer\> | — | @ElementCollection — column indexes for COMBINE |
| xmlPaths | List\<String\> | — | @ElementCollection — XML paths for COMBINE |
| valueSeparator | String | value_separator | DEFAULT '' |
| prefix | String | prefix | Prepended to result |
| suffix | String | suffix | Appended to result |
| postProcessSteps | List\<PostTransform\> | post_process_steps | @Column(JSON), @JdbcTypeCode(JSON) |
| pipeline | ReferencePipeline | — | @ManyToOne(LAZY), @JsonBackReference |

---

## Entity: BalanceConfig {#entity-balance}

**Table:** `balance_config`
**Key:** @MapsId → shared PK with `GFRFiletypeConfig`

| Field | Type | Column | Notes |
|---|---|---|---|
| id | Long | id | @Id, @MapsId |
| enabled | Boolean | enabled | NOT NULL, DEFAULT FALSE |
| balanceSheetIndex | Integer | balance_sheet_index | DEFAULT 0, nullable |
| multiBalanceMode | Boolean | multi_balance_mode | NOT NULL, DEFAULT FALSE |
| multiBalanceIdentifierCol | Integer | multi_balance_identifier_col | — |
| multiBalanceOpeningCol | Integer | multi_balance_opening_col | — |
| multiBalanceClosingCol | Integer | multi_balance_closing_col | — |
| multiBalanceSkipHeaderRows | Integer | multi_balance_skip_header_rows | DEFAULT 0 |
| useTransactionFilters | Boolean | use_transaction_filters | DEFAULT FALSE |
| openingBalanceRule | BalanceRule | — | @OneToOne, CascadeType.ALL, orphanRemoval=true, FetchType.EAGER |
| closingBalanceRule | BalanceRule | — | @OneToOne, CascadeType.ALL, orphanRemoval=true, FetchType.EAGER |
| filetypeConfig | GFRFiletypeConfig | — | @OneToOne, @MapsId, @JsonBackReference |

---

## Enums {#enums}

### RuleType

| Value | Description |
|---|---|
| DIRECT | Use the column value as-is |
| REGEX | Extract via regex pattern and capture group |
| SUBSTRING | Extract a substring by start position and length |
| COMBINE | Concatenate values from multiple columns |
| DB_LOOKUP | Look up a value from the database |
| CROSS_REFERENCE | Reference another parsed value |

### ConditionLogic

`AND`, `OR`

### BalanceExtractionMethod

`RUNNING_BALANCE`, `STATIC_VALUE`, `ROW_IDENTIFIER`, `CALCULATION`, `CALCULATE_FROM_TRANSACTIONS`, `DATABASE_QUERY_BALANCE`, `REGEX_EXTRACTION`, `XML_EXTRACTION`

---

## Request DTO {#request-dto}

**Class:** `GFRProductConfigRequest`

| Field | Type | Notes |
|---|---|---|
| id | Long | Present on update; absent on create |
| glMaintenanceId | Long | — |
| fileConfigId | Long | — |
| glMaintenanceName | String | Display only |
| sessionId | Long | nullable |
| moduleTypeId | Long | nullable |
| mgtType | String | "Reconciliation", "Settlement", or "Posting" |
| configName | String | — |
| parsingMethod | String | "delimited", "fixed_width", or "xml" |
| delimiter | String | — |
| customDelimiter | String | — |
| skipLines | int | — |
| sheetIndex | int | — |
| totalColumns | int | — |
| amountFormat | String | — |
| dataSheetIndexes | List\<Integer\> | Multi-sheet Excel |
| recordPath | String | XML record path |
| namespace | String | XML namespace URI |
| useNamespace | Boolean | — |
| columns | List\<GFRColumnConfigRequest\> | — |
| lineFilters | List\<LineFilterRuleRequest\> | @Builder.Default = empty list |
| trantypeFilter | GFRTrantypeFilterRequest | — |
| referencePipeline | ReferencePipelineRequest | — |
| balanceConfig | BalanceConfigRequest | — |
| fileValueBindings | List\<FileValueBindingRequest\> | — |
| amountComputationEnabled | Boolean | — |
| amountAdjustments | List\<AmountAdjustmentRequest\> | — |

---

## POST /api/v1/gfr/add — Create GFR configuration {#create}

**Method:** POST
**Path:** `/api/v1/gfr/add`
**Request body:** `GFRProductConfigRequest`
**Response:** HTTP 200

**Service logic:**
1. Checks `existsByGlMaintenanceIdAndFileConfigId` — throws `DuplicateResourceException` if true.
2. Builds the full entity tree from the request (product config → recon type → filetype → columns, filters, tran type filter, reference pipeline, balance config).
3. Persists via `productConfigRepo.save(productConfig)` — cascades to all children.
4. Sets `createdBy` from `getCurrentUser()`.

No audit trail call.

---

## PUT /api/v1/gfr/update — Update GFR configuration {#update}

**Method:** PUT
**Path:** `/api/v1/gfr/update`
**Request body:** `GFRProductConfigRequest` (must include `id`)
**Response:** HTTP 200

**Service logic:**
1. Loads existing `GFRProductConfig` by `id` — throws `ProductConfigNotFoundException` if not found.
2. Updates all fields on product config, recon type config, and filetype config.
3. Replaces child collections (columns, filters, amount adjustments, tran type filter, reference pipeline + rules, balance config) by deleting existing children and re-inserting from the request.
4. Sets `updatedBy` and `updatedAt`.
5. Persists via `productConfigRepo.save`.

No audit trail call.

---

## DELETE /api/v1/gfr/{id} — Delete GFR configuration {#delete}

**Method:** DELETE
**Path:** `/api/v1/gfr/{id}`
**Path param:** `id` (Long)
**Response:** HTTP 200

**Service logic:**
1. Loads `GFRProductConfig` by `id` — throws `ProductConfigNotFoundException` if not found.
2. Calls `productConfigRepo.delete(config)`.
3. JPA cascade + orphanRemoval deletes all children (recon type, filetype, columns, filters, tran type filter, reference pipeline, balance config).

Hard delete. No soft delete. No audit trail.

---

## GET /api/v1/gfr/ — List all configurations {#list}

**Method:** GET
**Path:** `/api/v1/gfr/`
**Query params:** `page` (int), `size` (int), `sort` (String)
**Response:** `Map<String, Object>` — HTTP 200

Uses a native query projection `GFRConfig` interface that joins all four levels and returns a flat summary row per configuration. Fields returned: `gpcId`, `createdAt`, `createdBy`, `updatedBy`, `mgtType`, `fileType`, `delimiter`, `skipLines`, `sheetIndex`, `totalColumns`, `amountFormat`, `glConfig` (formatted as "GL Name (GL Number)"), `fileName`, `fileExtension`, `sourceType`.

Response shape: `{ data: [], currentPage: int, totalItems: long, totalPages: int }`.

---

## GET /api/v1/gfr/{id} — Get by ID {#get-by-id}

**Method:** GET
**Path:** `/api/v1/gfr/{id}`
**Path param:** `id` (Long)
**Response:** `GFRProductConfig` — HTTP 200

Returns full entity with all children eagerly loaded. Used by the view detail and edit form.

---

## GET /api/v1/gfr/fileTypes — List file types {#file-types}

**Method:** GET
**Path:** `/api/v1/gfr/fileTypes`
**Response:** `List<String>` — HTTP 200

Returns available file types for the dropdown in the add/edit form.

---

## GET /api/v1/gfr/reconTypes — List recon types {#recon-types}

**Method:** GET
**Path:** `/api/v1/gfr/reconTypes`
**Response:** `List<String>` — HTTP 200

Returns available reconciliation types for the add/edit form.

---

## GET /api/v1/gfr/bridge-columns — Get bridge column names {#bridge-columns}

**Method:** GET
**Path:** `/api/v1/gfr/bridge-columns`
**Query param:** `glMaintenanceId` (Long)
**Response:** `List<String>` — HTTP 200

Returns the list of available bridge column names for a given GL. Used to populate the Bridge Column Name dropdown in the Column Configuration step.

---

## POST /api/v1/gfr/preview — Preview parsed transactions {#preview}

**Method:** POST
**Path:** `/api/v1/gfr/preview`
**Request body:** `GFRProductConfigRequest`
**Query params:** `reconDate` (String, yyyy-MM-dd), `page`, `size`, `sort`, `direction`, `searchValue`, `previewId` (optional String)
**Response:** `PreviewPageDTO` — HTTP 200

**Service logic:**
- If `previewId` is empty: reads the actual file using the configuration, parses all rows, caches the result under a new UUID `previewId`.
- If `previewId` is provided: retrieves the cached result and skips file re-reading.
- Applies search, sort, and pagination on the cached result set.
- Returns parsed rows with all mapped column values and the `previewId` for subsequent calls.

---

## POST /api/v1/gfr/preview/rrn — Preview reference pipeline {#preview-rrn}

**Method:** POST
**Path:** `/api/v1/gfr/preview/rrn`
**Request body:** `GFRProductConfigRequest`
**Query params:** `reconDate`, `previewId`, `page`, `size`
**Response:** extracted reference per parsed row — HTTP 200

Runs the reference pipeline against the cached preview rows and returns which rule matched and what value was extracted for each row.

---

## POST /api/v1/gfr/preview/balance — Preview balance extraction {#preview-balance}

**Method:** POST
**Path:** `/api/v1/gfr/preview/balance`
**Request body:** `GFRProductConfigRequest`
**Query params:** `reconDate`, `previewId`
**Response:** `BalanceExtractionResult` — HTTP 200

Runs the balance extraction config against the cached preview and returns the extracted opening and closing balances.

---

## Repository {#repository}

**Primary:** `GFRProductConfigRepo` — extends `JpaRepository<GFRProductConfig, Long>`

| Method | Purpose |
|---|---|
| `getAllGFRConfigs(Pageable)` | Native query returning flat `GFRConfig` projection joined across 4 tables |
| `existsByGlMaintenanceIdAndFileConfigId(Long, Long)` | Duplicate check before insert |
| `findByGlMaintenanceIdAndFileConfigId(Long, Long)` | Exact lookup |

Supporting repos (simple CRUD, no custom queries): `GFRReconTypeConfigRepo`, `GFRFiletypeConfigRepo`, `GFRFileColumnConfigRepo`, `GFRTrantypeFilterRepo`, `ReferencePipelineRepo`, `ReferenceRuleRepo`, `BalanceConfigRepository`.

---

## Audit logging {#audit}

**No `AuditTrailProvider.log()` calls** exist in `GFRService` or `GFRController`. Audit trail for GFR is limited to:
- `createdBy` / `createdAt` fields on `GFRProductConfig` (set at create time via `getCurrentUser()`).
- `updatedBy` / `updatedAt` fields (set at update time).
- `ReferencePipeline` entity carries its own `@CreationTimestamp` and `@UpdateTimestamp` fields.

No delete actor is recorded. No event history is available through the standard audit trail UI for GFR operations.

---

## Edge cases {#edge-cases}

1. **No approval workflow.** Create, update, and delete all take effect immediately. There is no PENDING state, no maker-checker, and no reject path for GFR configurations.

2. **Unique constraint is service-layer only.** The `(glMaintenanceId, fileConfigId)` uniqueness check uses `existsByGlMaintenanceIdAndFileConfigId`. There is no database unique index. Concurrent creates could bypass the check and produce duplicate records.

3. **@MapsId shared primary keys.** `GFRTrantypeFilter`, `ReferencePipeline`, and `BalanceConfig` all use `@MapsId` — their `id` equals their parent `GFRFiletypeConfig.id`. This means deleting and re-creating a `GFRFiletypeConfig` would reuse the same PK for these children.

4. **Update replaces all children.** On update, the service deletes existing column configs, line filters, amount adjustments, and rebuilds them from the request DTO. Reference rules are similarly orphan-removed via the parent pipeline. This is a full replace, not a partial sync — any child not present in the request is deleted.

5. **Preview cache is session-scoped.** The `previewId` UUID identifies a cached set of parsed rows stored in server memory (or a cache store). Cache entries are not persisted to the database and are lost on server restart. The `previewId` is meaningless across sessions.

6. **`dataSheetIndexes` stored as CSV string.** Multiple Excel sheet indexes are stored in a single `VARCHAR(500)` column as comma-separated integers, not as an `@ElementCollection`. Parsing requires splitting on comma.

7. **`conditions` and `postProcessSteps` stored as JSON columns.** `ReferenceRule.conditions` and `ReferenceRule.postProcessSteps` use `@JdbcTypeCode(JSON)` — they are stored as JSON text in the database column. Schema changes to these structures do not require a migration.

8. **`debitIdentifier` / `creditIdentifier` legacy fields.** `GFRTrantypeFilter` has both single-value (`debitIdentifier`, `creditIdentifier`) and multi-value (`debitIdentifiers`, `creditIdentifiers`) fields. The multi-value fields supersede the legacy singles; both exist for backwards compatibility.

9. **No audit trail.** GFR is the only System Configurations feature with no `AuditTrailProvider` integration. Changes cannot be traced through the audit trail UI.

10. **Angular list uses `size=1000`.** The list component fetches all configurations in a single page of 1 000 records. There is no server-side search or filter — client-side filtering is applied on the JSON string representation of each row.
