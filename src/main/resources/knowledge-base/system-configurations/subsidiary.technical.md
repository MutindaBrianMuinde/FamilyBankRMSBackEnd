---
module: System Configurations
feature: Subsidiary
doc_type: technical
doc_id: subsidiary-technical
version: 1
last_updated: 2026-08-12
---

# Subsidiary — Technical Documentation

> Backend module: `co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations`  
> Base URL: `/api/v1/subsidiary-config`

## Overview {#overview}

The Subsidiary resource is the root organisational entity. Module Types, GL Maintenance records, and reconciliation contexts reference a subsidiary by ID. All write operations are audit-logged via `AuditTrailProvider`. Deletion is a soft delete — `status` is set to `false`; the row is never removed from the database.

---

## Data Model {#data-model}

**Entity:** `Subsidiary`  
**Table:** `subsidiary`

| Column | Java type | DB type | Notes |
|---|---|---|---|
| `id` | `Long` | BIGINT (PK, identity) | Auto-generated |
| `subsidiaryName` | `String` | VARCHAR | Required |
| `subsidiaryCode` | `String` | VARCHAR | Required; unique; alphanumeric; UI enforces max 2 chars |
| `shortName` | `String` | VARCHAR | Required; unique; backend `@Size(max=5)`; UI enforces max 3 chars |
| `status` | `Boolean` | BOOLEAN | Default `true`; set to `false` on soft delete |
| `createdAt` | `LocalDateTime` | TIMESTAMP | Auto-set by `@CreationTimestamp` |
| `updatedAt` | `LocalDateTime` | TIMESTAMP | Auto-set by `@UpdateTimestamp` |
| `createdBy` | `String` | VARCHAR | Set to authenticated user's full name or email |
| `updatedBy` | `String` | VARCHAR | Set on update and soft-delete |
| `deletedBy` | `String` | VARCHAR | Set on soft-delete only |

---

## Request DTO {#dto}

**Class:** `SubsidiaryRequestDTO`

```json
{
  "subsidiaryName": "string (required, not blank)",
  "subsidiaryCode": "string (required, not blank, alphanumeric [a-zA-Z0-9]+)",
  "shortName":      "string (required, not blank, max 5 chars)",
  "status":         true
}
```

**Validation annotations:**

| Field | Constraints |
|---|---|
| `subsidiaryName` | `@NotBlank` |
| `subsidiaryCode` | `@NotBlank`, `@Pattern(regexp = "^[a-zA-Z0-9]+$")` |
| `shortName` | `@NotBlank`, `@Size(max = 5)` |
| `status` | Optional; defaults to `true` |

> Note: The UI additionally enforces `maxlength="2"` on `subsidiaryCode` and `maxlength="3"` on `shortName`, making those constraints stricter on the client side than the backend DTO.

---

## Endpoints {#endpoints}

### POST `/api/v1/subsidiary-config/create` {#create}

Creates a new subsidiary.

**Request body:** `SubsidiaryRequestDTO` (JSON)

**Success response:** `200 OK`
```json
{ "message": "Subsidiary created successfully", "statusCode": 200 }
```

**Business logic:**
1. Checks `SubsidiaryConfigRepo.findBySubsidiaryCode(dto.getSubsidiaryCode())` — if present, throws `DuplicateKeyException` and logs a `FAILED` audit event.
2. Copies DTO fields onto a new `Subsidiary` entity via `BeanUtils.copyProperties`.
3. Sets `createdBy` from the authenticated principal's full name (or email as fallback).
4. Saves via `subsidiaryConfigRepo.save(...)`.
5. Logs `AuditEventType.CREATE / AuditEventStatus.SUCCESS`.

**Error responses:**

| Condition | HTTP status | Message |
|---|---|---|
| Duplicate `subsidiaryCode` | 409 (DuplicateKeyException) | "Subsidiary Code '{code}' already exists" |
| Validation failure | 400 | Field-level constraint messages |

---

### PUT `/api/v1/subsidiary-config/update/{id}` {#update}

Updates an existing subsidiary.

**Path param:** `id` (Long)  
**Request body:** `SubsidiaryRequestDTO` (JSON)

**Success response:** `200 OK`
```json
{ "message": "Subsidiary updated successfully" }
```

**Business logic:**
1. Loads existing entity by `id` — throws `ApiException(NOT_FOUND)` if missing.
2. Checks for duplicate `subsidiaryCode` (any record with that code already in the repo).
3. Checks `existsBySubsidiaryNameAndIdNot(name, id)` — rejects if another record uses that name.
4. Checks `findByShortName(shortName)` — rejects if another record uses that short name.
5. Copies DTO fields, preserving `id`, `createdBy`, `createdAt`, `updatedAt`.
6. Sets `updatedBy` from authenticated principal.
7. Saves and logs changed fields as an audit diff map.

**Note:** The duplicate check on `update` uses `findBySubsidiaryCode` (which would also match the record being updated if the code hasn't changed). This is a known edge case — updating a subsidiary without changing the code may trigger a false duplicate error. Verify current behaviour before relying on update-without-code-change.

**Error responses:**

| Condition | HTTP status |
|---|---|
| Subsidiary not found | 404 |
| Duplicate code / name / short name | 409 |
| Validation failure | 400 |

---

### DELETE `/api/v1/subsidiary-config/soft-delete/{id}` {#soft-delete}

Deactivates a subsidiary (soft delete).

**Path param:** `id` (Long)

**Success response:** `200 OK`
```json
{ "message": "Subsidiary deactivated" }
```

**Business logic:**
1. Loads entity — throws `ApiException(NOT_FOUND)` if missing.
2. Sets `status = false`.
3. Sets `updatedBy` and `deletedBy` from authenticated principal.
4. Saves entity.
5. Logs `AuditEventType.DELETE / AuditEventStatus.SUCCESS` with `status` change diff.

**Side effect:** The record remains in the `subsidiary` table with `status = false`. The list endpoint (`/getAll`) returns all records regardless of status — the UI currently renders all rows from the response without a client-side status filter.

---

### GET `/api/v1/subsidiary-config/getAll` {#get-all}

Returns a paginated list of all subsidiaries (active and inactive).

**Query parameters:**

| Param | Type | Default | Description |
|---|---|---|---|
| `page` | int | `0` | Zero-based page index |
| `size` | int | `10` | Page size |
| `sortBy` | String | `"id"` | Field to sort by |
| `direction` | String | `"asc"` | `"asc"` or `"desc"` |

**Success response:** `200 OK`
```json
{
  "result": {
    "data": [ /* Subsidiary[] */ ],
    "pageNumber": 0,
    "totalElements": 5,
    "totalPages": 1,
    "message": "Subsidiaries fetched successfully."
  }
}
```
Response is built by `ResponseBuilder.paged(...)` returning an `ApiResponse` wrapper.

---

### GET `/api/v1/subsidiary-config/search` {#search}

Full-text search across `subsidiaryName`, `subsidiaryCode`, and `shortName` (case-insensitive LIKE).

**Query parameters:**

| Param | Type | Required | Description |
|---|---|---|---|
| `searchValue` | String | Yes | Keyword to search |
| `page` | int | No (default `0`) | Page index |
| `size` | int | No (default `10`) | Page size |
| `sortBy` | String | No | Sort field |
| `direction` | String | No | `"asc"` or `"desc"` |

**JPQL query (repository):**
```sql
SELECT s FROM Subsidiary s WHERE
  LOWER(s.subsidiaryName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(s.subsidiaryCode) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(s.shortName)      LIKE LOWER(CONCAT('%', :keyword, '%'))
```

**Success response:** `200 OK` — same `ApiResponse` paged structure as `/getAll`.  
Message is `"No subsidiaries found with key word"` if empty.

---

### GET `/api/v1/subsidiary-config/{id}` {#get-by-id}

Returns a single subsidiary by its primary key.

**Path param:** `id` (Long)

**Success response:** `200 OK` — the raw `Subsidiary` entity (not wrapped in `ApiResponse`).

**Error response:** `404` via `ApiException` if not found.

---

## Repository queries {#repository}

**Interface:** `SubsidiaryConfigRepo extends JpaRepository<Subsidiary, Long>`

| Method | Used by |
|---|---|
| `findBySubsidiaryCode(String)` | Duplicate check on create and update |
| `findByShortName(String)` | Duplicate check on update |
| `existsBySubsidiaryNameAndIdNot(String, Long)` | Duplicate check on update |
| `existsBySubsidiaryCodeAndIdNot(String, Long)` | Available; not currently called in update path |
| `existsByShortNameAndIdNot(String, Long)` | Available; not currently called in update path |
| `searchSubsidiaries(String, Pageable)` | Search endpoint |
| `findByStatus(boolean, Pageable)` | Available; not currently used by any endpoint |
| `findAll(Pageable)` | getAll endpoint |

---

## Audit logging {#audit}

All mutating operations call `AuditTrailProvider.log(...)` with:
- **Resource:** `"SUBSIDIARY_CONFIGURATIONS"`
- **Event type:** `CREATE`, `UPDATE`, or `DELETE`
- **Status:** `SUCCESS` or `FAILED`
- **Changes map:** field-level diff on update (`from`/`to` pairs); `status` diff on delete.
- **Actor:** authenticated user's full name or email.

---

## Frontend service calls {#frontend}

Angular service: `ConfigshandlerService`  
Base URL field: `subsidiary_url = environment.apiUrl + "/api/v1/subsidiary-config"`

| Service method | HTTP call |
|---|---|
| `getAllSubsidiaries(page, size, sortBy, direction)` | `GET /getAll?page=&size=&sortBy=&direction=` |
| `searchAllSubsidiaries({page, size, sortBy, direction, searchValue})` | `GET /search?searchValue=&...` |
| `createSubsidiary(payload)` | `POST /create` |
| `updateSubsidiary(id, payload)` | `PUT /update/{id}` |
| `deleteSub(id)` | `DELETE /soft-delete/{id}` |
| `getSubsidiaryById(id)` | `GET /{id}` |

---

## Known edge cases {#edge-cases}

1. **Update with unchanged code:** The `update` service calls `findBySubsidiaryCode(dto.getSubsidiaryCode())` without excluding the current record's own code. If the code is not changed during an update, the query will find the existing record and may throw a `DuplicateKeyException`. The correct fix is to replace this check with `existsBySubsidiaryCodeAndIdNot(code, id)`, which is already available in the repository.

2. **Soft delete visibility:** `/getAll` returns subsidiaries of all statuses. The UI list renders all rows returned from the API. Deleted subsidiaries are hidden only if the UI filters them — verify whether the current UI applies a client-side `status === true` filter consistently.

3. **Short name size mismatch:** Backend DTO allows `shortName` up to 5 characters (`@Size(max=5)`); the UI enforces `maxlength="3"`. Any direct API call bypassing the UI can create a short name of 4–5 characters.
