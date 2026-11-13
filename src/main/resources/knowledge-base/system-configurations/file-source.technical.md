---
module: System Configurations
feature: File Source
doc_type: technical
doc_id: file-source-technical
version: 1
last_updated: 2026-08-12
---

# File Source — Technical Documentation

> Backend module: `co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs`  
> Base URL: `/api/v1/source-locations`

## Overview {#overview}

`SourceLocation` defines the connection details for fetching a file into the reconciliation pipeline. Each record is a `@OneToOne` (mandatory) association to a `FileConfig`. The entity supports four transport types (SFTP, DATABASE, EMAIL, API) with type-specific fields, two `@OneToMany` child collections (`ApiHeader`, `ApiAttribute`), and password encryption via AES/ECB/PKCS5Padding. Deletion is a **soft delete** implemented via Hibernate `@SQLDelete` which sets `deleted_by = 'SYSTEM'`; `@Where(clause = "deleted_by IS NULL")` filters soft-deleted rows from all JPA queries automatically.

---

## Data Model — SourceLocation {#data-model}

**Entity:** `SourceLocation`  
**Table:** `source_location`  
**Soft delete:** `@SQLDelete(sql = "UPDATE source_location SET deleted_by = 'SYSTEM' WHERE id = ?")` + `@Where(clause = "deleted_by IS NULL")`

| Column | Java type | JPA / Constraint | Notes |
|---|---|---|---|
| `id` | `Long` | `@Id`, `@GeneratedValue(IDENTITY)` | PK |
| `recon_file_config_id` | `Long` (FK) | `@OneToOne(LAZY)`, `@JoinColumn(nullable=false)` | Required; parent FileConfig |
| `sourceType` | `SourceType` enum | `@Enumerated(STRING)`, default `LOCAL` | SFTP, API, LOCAL, DATABASE, EMAIL |
| `targetType` | `TargetType` enum | `@Enumerated(STRING)`, default `FILE` | FILE or FOLDER |
| `localPath` | `String` | `@Column(columnDefinition="TEXT")` | Local storage path |
| `remotePath` | `String` | `@Column(columnDefinition="TEXT")` | Remote path / API endpoint |
| `hostname` | `String` | `@Column(length=255)` | Server host or email provider |
| `port` | `Integer` | `@Column` | Connection port |
| `username` | `String` | `@Column(length=255)` | Login user or email address |
| `password` | `String` | `@Column(length=255)` | AES-encrypted password |
| `clientId` | `String` | `@Column(length=255)` | OAuth2 client ID |
| `clientSecret` | `String` | `@Column(length=255)` | OAuth2 client secret |
| `apiKey` | `String` | `@Column(length=500)` | API key for API_KEY auth |
| `httpMethod` | `String` | `@Column(length=500)` | GET, POST, PUT, DELETE, PATCH |
| `protocol` | `String` | `@Column(length=255)` | HTTP or HTTPS |
| `query` | `String` | `@Column(columnDefinition="TEXT")` | SQL / database query |
| `databaseType` | `String` | `@Column(length=50)` | MYSQL, POSTGRESQL, ORACLE, SQLSERVER, MONGODB |
| `databaseName` | `String` | `@Column(length=255)` | Database / schema name |
| `collectionName` | `String` | `@Column(length=255)` | MongoDB collection name |
| `authDatabase` | `String` | `@Column(length=255)`, default `"admin"` | MongoDB auth database |
| `authType` | `AuthType` enum | `@Enumerated(STRING)`, default `NONE` | NONE, BASIC, BEARER, OAUTH_CLIENT |
| `bodyType` | `BodyType` enum | `@Enumerated(STRING)`, default `JSON` | JSON, XML, FORM_DATA, RAW, NONE |
| `responseFormat` | `String` | `@Column(columnDefinition="TEXT")` | API response format spec |
| `responseDataPath` | `String` | `@Column` | JSONPath to extract response data |
| `tokenPath` | `String` | `@Column` | JSONPath to extract auth token |
| `dateOffsetDays` | `Integer` | `@Column`, default `0` | Day offset for file date resolution |
| `status` | `Boolean` | `@Column`, default `true` | Active/Inactive |
| `fileNames` | `List<String>` | `@ElementCollection` | File names to process |
| `fromEmails` | `List<String>` | `@ElementCollection` | Sender emails (EMAIL type) |
| `apiHeaders` | `List<ApiHeader>` | `@OneToMany(cascade=ALL, orphanRemoval=true)` | HTTP headers |
| `apiAttributes` | `List<ApiAttribute>` | `@OneToMany(cascade=ALL, orphanRemoval=true)` | Request params / body attrs |
| `createdAt` | `LocalDateTime` | `@PrePersist`, `updatable=false` | Auto-set on create |
| `updatedAt` | `LocalDateTime` | `@PreUpdate` | Auto-set on update |
| `createdBy` | `String` | `@Column(length=255, updatable=false)` | User name/email |
| `createdByEmail` | `String` | `@Column(length=255)` | Creator email |
| `updatedBy` | `String` | `@Column(length=255)` | Last modifier name/email |
| `updatedByEmail` | `String` | `@Column(length=255)` | Last modifier email |
| `deletedBy` | `String` | `@Column(length=255)` | Set to `"SYSTEM"` on soft delete |

---

## Child entities {#child-entities}

**ApiHeader** — table `api_header`

| Column | Type | Notes |
|---|---|---|
| `id` | `Long` | PK |
| `source_location_id` | `Long` (FK) | `@ManyToOne(LAZY)` → `SourceLocation`; `@JsonBackReference` |
| `headerName` | `String` | HTTP header name |
| `headerValue` | `String` | HTTP header value |

**ApiAttribute** — table `api_attribute`

| Column | Type | Notes |
|---|---|---|
| `id` | `Long` | PK |
| `source_location_id` | `Long` (FK) | `@ManyToOne(LAZY)` → `SourceLocation`; `@JsonBackReference` |
| `attributeName` | `String` | Parameter / body field name |
| `attributeValue` | `String` | Parameter / body field value |
| `type` | `AttributeType` enum | `PARAMS`, `REQUEST_BODY`, or `PATH_VARIABLE` |

---

## Enums {#enums}

**SourceType:** `SFTP`, `API`, `LOCAL`, `DATABASE`, `EMAIL`

**TargetType:** `FILE`, `FOLDER`

**AuthType:** `NONE`, `BASIC`, `BEARER`, `OAUTH_CLIENT`

**BodyType:** `JSON`, `XML`, `FORM_DATA`, `RAW`, `NONE`

**AttributeType:** `PARAMS`, `REQUEST_BODY`, `PATH_VARIABLE`

---

## Request / Response DTOs {#dto}

**SourceLocationRequest** (input):

| Field | Type | Validation | Notes |
|---|---|---|---|
| `sourceType` | `SourceType` | `@NotNull` | Required |
| `reconFileConfigId` | `Long` | `@NotNull` | Required; must exist in `file_config` |
| `localPath` | `String` | `@Sanitize` | XSS-sanitized |
| `remotePath` | `String` | `@Sanitize` | |
| `hostname` | `String` | `@Sanitize` | |
| `port` | `Integer` | — | |
| `username` | `String` | `@Sanitize` | |
| `password` | `String` | `@Sanitize` | Encrypted before persistence |
| `databaseType` | `String` | — | Required for DATABASE type |
| `databaseName` | `String` | — | Required for DATABASE type |
| `authType` | `AuthType` | — | |
| `bodyType` | `BodyType` | — | |
| `httpMethod` | `String` | — | |
| `protocol` | `String` | — | |
| `apiKey` / `clientId` / `clientSecret` | `String` | `@Sanitize` | Auth-type conditional |
| `responseDataPath` / `tokenPath` | `String` | — | API-type |
| `dateOffsetDays` | `Integer` | — | Default 0 |
| `apiHeaders` | `List<ApiHeaderRequestDto>` | — | headerName + headerValue, both `@NotBlank` |
| `apiAttributes` | `List<ApiAttributeRequestDto>` | — | attributeName + attributeValue (`@NotBlank`), type (`@NotNull`) |

**SourceLocationResponse** (output): mirrors request fields plus:
- `id` (Long)
- `reconFileConfig` → `ReconFileConfigSummary` (id, fileName, fileType, sourceType, hasDateFormat, glMaintenance summary)
- `createdBy`, `updatedBy`, `createdAt`, `updatedAt`

---

## POST `/api/v1/source-locations` — Create {#create}

**Request body:** `SourceLocationRequest` (JSON, `@Valid`)

**Success response:** `201 Created` — `ApiResponse<SourceLocationResponse>`

**Business logic:**
1. Validates `reconFileConfigId` resolves to an existing `FileConfig`; throws `ResourceNotFoundException` if missing.
2. **EMAIL duplicate check:** If `sourceType = EMAIL`, calls `findByUsernameAndSourceType(username, EMAIL)`; throws `MailServiceException` if the email address is already registered as an EMAIL source.
3. Sets `createdAt` via `@PrePersist`, `createdBy` and `createdByEmail` from authenticated principal.
4. Encrypts password using `encryptPassword(password, encrypt=true)` — AES/ECB/PKCS5Padding, secret key from `${secret.key}`, Base64-encoded.
5. Saves `SourceLocation` entity; cascade saves `ApiHeader` and `ApiAttribute` children.
6. Returns mapped `SourceLocationResponse`.

**Error responses:**

| Condition | Exception |
|---|---|
| `reconFileConfigId` not found | `ResourceNotFoundException` |
| Duplicate email + EMAIL sourceType | `MailServiceException` |
| `@Valid` constraint failure | `400` |

---

## PUT `/api/v1/source-locations/{id}` — Update {#update}

**Path param:** `id` (Long)  
**Request body:** `SourceLocationRequest` (JSON, `@Valid`)

**Success response:** `200 OK` — `ApiResponse<SourceLocationResponse>`

**Business logic:**
1. Loads existing `SourceLocation` by `id`; throws `ResourceNotFoundException` if not found.
2. Updates `reconFileConfig` reference by ID (no fetch — avoids N+1).
3. Updates all mutable fields from request.
4. Encrypts password.
5. Sets `updatedAt` via `@PreUpdate`, `updatedBy` and `updatedByEmail` from principal.
6. Deletes all existing `ApiHeader` and `ApiAttribute` records via `deleteBySourceLocationId`, then saves new ones from the request list.
7. Saves and returns `SourceLocationResponse`.

> Note: Headers and attributes are fully replaced on every update — there is no merge/patch for child collections.

---

## DELETE `/api/v1/source-locations/{id}` — Soft delete {#delete}

**Path param:** `id` (Long)

**Success response:** `200 OK` — `ApiResponse<Void>`

**Mechanism:** Hibernate `@SQLDelete` issues `UPDATE source_location SET deleted_by = 'SYSTEM' WHERE id = ?`. The row stays in the database. `@Where(clause = "deleted_by IS NULL")` excludes it from all subsequent JPA queries automatically.

The `ApiHeader` and `ApiAttribute` children are **not** soft-deleted — they remain in their tables and orphan removal does not fire on a soft delete.

---

## GET `/api/v1/source-locations` — Get all (paginated) {#get-all}

**Query parameters:**

| Param | Default | Description |
|---|---|---|
| `page` | `0` | Zero-based page index |
| `size` | `10` | Page size |
| `sortBy` | `"id"` | Sort field |
| `direction` | `"asc"` | `"asc"` or `"desc"` |

**Repository call:** `findAllWithGl(pageable)` — `SELECT sl FROM SourceLocation sl JOIN FETCH sl.reconFileConfig fc JOIN FETCH fc.glMaintenance`

**Success response:** `200 OK` — `ApiResponse<Page<SourceLocationResponse>>`

---

## GET `/api/v1/source-locations/search` — Search {#search}

**Query parameters:** `searchValue`, `page`, `size`, `sortBy`, `direction`

**JPQL (case-insensitive LIKE across 7 fields):**
```sql
SELECT sl FROM SourceLocation sl WHERE
  LOWER(sl.hostname)                                         LIKE LOWER(CONCAT('%', :query, '%')) OR
  LOWER(sl.sourceType)                                       LIKE LOWER(CONCAT('%', :query, '%')) OR
  LOWER(sl.reconFileConfig.glMaintenance.glNumber)           LIKE LOWER(CONCAT('%', :query, '%')) OR
  LOWER(sl.reconFileConfig.glMaintenance.glName)             LIKE LOWER(CONCAT('%', :query, '%')) OR
  LOWER(sl.reconFileConfig.glMaintenance.moduleType.moduleName) LIKE LOWER(CONCAT('%', :query, '%')) OR
  LOWER(sl.reconFileConfig.fileType)                         LIKE LOWER(CONCAT('%', :query, '%')) OR
  LOWER(sl.reconFileConfig.fileName)                         LIKE LOWER(CONCAT('%', :query, '%'))
```

---

## GET `/api/v1/source-locations/{id}` — Get by ID {#get-by-id}

**Path param:** `id` (Long)

**Repository call:** `findByIdWithFileConfig(id)` — `SELECT s FROM SourceLocation s LEFT JOIN FETCH s.reconFileConfig WHERE s.id = :id`

**Error:** `404 ResourceNotFoundException` if not found.

---

## GET `/api/v1/source-locations/status` — Get by status {#get-by-status}

**Query params:** `active` (Boolean), `page`, `size`, `sortBy`, `direction`

**Repository call:** `findByStatus(active, pageable)`

**Success response:** `200 OK` — `ApiResponse<Page<SourceLocationResponse>>`

---

## PATCH `/api/v1/source-locations/file-sources/{id}/activate` — Activate {#activate}

Sets `status = true` on a previously deactivated source location.

**Path param:** `id` (Long)

**Success response:** `200 OK` — `ApiResponse`

---

## GET `/api/v1/source-locations/db-export/{id}/{date}` — DB export {#db-export}

Triggers a manual export of database transactions for the given source location and date.

**Path params:** `id` (Long), `date` (String — date string)

**Success response:** `200 OK` — `String("Export done!")`

**Delegated to:** `DatabaseTransactionExportService`

---

## Repository queries {#repository}

**Interface:** `SourceLocationRepository extends JpaRepository<SourceLocation, Long>`

All queries respect `@Where(clause = "deleted_by IS NULL")` automatically.

| Method | Return type | Purpose |
|---|---|---|
| `findAllWithGl(Pageable)` | `Page<SourceLocation>` | JOIN FETCH fileConfig + GL; used for list |
| `findByIdWithFileConfig(Long)` | `Optional<SourceLocation>` | LEFT JOIN FETCH fileConfig; used for getById |
| `findByStatus(Boolean, Pageable)` | `Page<SourceLocation>` | Filter active/inactive |
| `findAllByReconFileConfigId(Long)` | `List<SourceLocation>` | All sources for a FileConfig |
| `findBySourceType(SourceType)` | `List<SourceLocation>` | All sources of a given type |
| `findByUsernameAndSourceType(String, SourceType)` | `Optional<SourceLocation>` | EMAIL uniqueness check |
| `findByReconFileConfigIdAndSourceType(Long, SourceType)` | `Optional<SourceLocation>` | Specific source per config + type |
| `findByReconFileConfigId(Long)` | `Optional<SourceLocation>` | Quick lookup by FileConfig ID |
| `findByReconFileConfig_GlMaintenance_ModuleType_Id(Long)` | `Optional<SourceLocation>` | Lookup via module type |
| `search(String, Pageable)` | `Page<SourceLocation>` | 7-field LIKE search |
| `findDistinctThirdParty(Set<Long>)` | `List<SourceLocationFileConfigDTO>` | Distinct paths for THIRDPARTY DESTINATION files |
| `findDistinctCore(Set<Long>)` | `List<SourceLocationConfigDTO>` | Distinct paths for CORE SOURCE files |

**Child repositories:**
- `ApiHeaderRepository` — `findBySourceLocationId(Long)`, `deleteBySourceLocationId(Long)`
- `ApiAttributeRepository` — `findBySourceLocationId(Long)`, `deleteBySourceLocationId(Long)`

---

## Password encryption {#encryption}

- **Algorithm:** AES/ECB/PKCS5Padding
- **Key source:** `${secret.key}` (application property; must be a 32-character hex-encoded string for 128-bit AES)
- **Storage:** Base64-encoded ciphertext
- **Service method:** `encryptPassword(password: String, encrypt: Boolean)` — pass `true` to encrypt, `false` to decrypt
- **Applied on:** create and update; the encrypted value is returned in `SourceLocationResponse.password`

---

## Frontend service calls {#frontend}

**Angular service:** `ConfigshandlerService`  
**Base URL field:** `environment.apiUrl + "/api/v1/source-locations"`

| Service method | HTTP call |
|---|---|
| `getAllFileSources(page, size, sortBy, direction)` | `GET /api/v1/source-locations` |
| `getAllFileSourcesForDropdown()` | `GET /api/v1/source-locations?page=0&size=1000` |
| `searchAllFileSources(params)` | `GET /api/v1/source-locations/search?searchValue=&...` |
| `createFileSource(data)` | `POST /api/v1/source-locations` |
| `updateFileSource(id, data)` | `PUT /api/v1/source-locations/{id}` |
| `deleteFileSource(id)` | `DELETE /api/v1/source-locations/{id}` |
| `getFileSourceById(id)` | `GET /api/v1/source-locations/{id}` |
| `activateFileSource(id)` | `PATCH /api/v1/source-locations/file-sources/{id}/activate` |

Connection test methods (called before form submit for SFTP/DATABASE):
- `reconService.testSftpConnection(payload)` — tests SFTP reachability
- `reconService.testDatabaseConnection(payload)` — tests DB reachability

---

## Audit trail {#audit}

File Source does **not** use `AuditTrailProvider`. Audit data is embedded directly on the entity:

| Field | Set when |
|---|---|
| `createdBy` | Create — user full name or email; immutable (`updatable=false`) |
| `createdByEmail` | Create; immutable |
| `updatedBy` | Every update |
| `updatedByEmail` | Every update |
| `createdAt` | `@PrePersist`; immutable |
| `updatedAt` | `@PreUpdate` |
| `deletedBy` | Set to `"SYSTEM"` by `@SQLDelete` on soft delete |

---

## Known edge cases {#edge-cases}

1. **Soft delete sets deletedBy to the literal string `"SYSTEM"`:** The `@SQLDelete` annotation hard-codes the actor as `"SYSTEM"` regardless of who triggered the deletion. The actual user is not recorded in the `deletedBy` field.

2. **Child records (ApiHeader, ApiAttribute) are not soft-deleted:** When a `SourceLocation` is soft-deleted, the Hibernate `@SQLDelete` only updates the parent row. Child `ApiHeader` and `ApiAttribute` rows remain in their tables unreferenced. Orphan removal does not fire on soft delete.

3. **Header and attribute full replacement on update:** Every `PUT` call deletes all existing `ApiHeader` and `ApiAttribute` rows via `deleteBySourceLocationId` and recreates them from the request body. Sending an empty list silently removes all headers/attributes.

4. **EMAIL uniqueness is service-layer only:** The constraint `(username, sourceType=EMAIL)` is enforced in service code, not by a database unique index. Concurrent create requests could bypass it.

5. **Password returned in response (encrypted):** `SourceLocationResponse.password` contains the AES-encrypted Base64 value — it is not masked in the API response.

6. **`getAllFileSourcesForDropdown` fetches up to 1,000 records:** `size=1000` is passed for dropdown population. Large deployments may need a search-as-you-type endpoint instead.

7. **`LOCAL` SourceType exists but has no UI form:** The `SourceType` enum includes `LOCAL` but the Angular add form only renders specific fields for SFTP, DATABASE, EMAIL, and API. A `LOCAL` source type can only be created via direct API call.

8. **Connection test is UI-enforced only:** The submit button for SFTP and DATABASE sources is disabled until a successful connection test. The backend create endpoint does not perform a connection test — a misconfigured source can be saved via direct API call.
