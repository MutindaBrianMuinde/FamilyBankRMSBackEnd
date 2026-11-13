---
module: System Configurations
feature: Currency
doc_type: technical
doc_id: currency-technical
version: 1
last_updated: 2026-08-12
---

# Currency — Technical Documentation

> Backend module: `co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs`  
> Base URL: `/api/v1/currencies`

## Overview {#overview}
changed.
The Currency resource defines monetary units referenced by GL accounts, reconciliation contexts, and balance entries. All write operations are audit-logged via `AuditTrailProvider`. Deletion is a soft delete — `status` is set to `false`; the row is never removed from the database. The frontend list component applies a client-side `status === true` filter, so inactive currencies are excluded from the UI even though the `/api/v1/currencies` endpoint returns all records.

---

## Data Model {#data-model}

**Entity:** `Currency`  
**Table:** `currency`

| Column | Java type | Notes |
|---|---|---|
| `id` | `Long` | PK, auto-increment (IDENTITY) |
| `currencyName` | `String` | Required; unique; UI enforces exactly 3 chars, uppercase |
| `currencyCode` | `String` | Required; unique; UI enforces exactly 3 chars, uppercase |
| `status` | `Boolean` | Default `true`; set to `false` on soft delete |
| `createdAt` | `LocalDateTime` | Auto-set by `@CreationTimestamp` |
| `updatedAt` | `LocalDateTime` | Auto-set by `@UpdateTimestamp` |
| `createdBy` | `String` | Authenticated user's full name or email |
| `updatedBy` | `String` | Set on update and soft-delete |
| `deletedBy` | `String` | Set on soft-delete only |

---

## Request DTO {#dto}

**Class:** `CurrencyRequest`

```json
{
  "currencyName": "string (required, max 100 chars)",
  "currencyCode": "string (required, max 3 chars)",
  "status":       true
}
```

| Field | Constraints |
|---|---|
| `currencyName` | `@NotBlank`, `@Size(max=100)` |
| `currencyCode` | `@NotBlank`, `@Size(max=3)` |
| `status` | Optional; defaults to `true` |

> Note: The UI enforces exactly 3 characters on both `currencyName` and `currencyCode` via `minlength="3"` and `maxlength="3"`. The backend DTO allows `currencyName` up to 100 characters — direct API calls can create names longer than 3 characters.

---

## POST `/api/v1/currencies` — Create currency {#create}

Creates a new currency.

**Request body:** `CurrencyRequest` (JSON, `@Valid`)

**Success response:** `200 OK`
```json
{ "message": "Currency created successfully", "statusCode": 200 }
```

**Business logic:**
1. Checks `currencyRepository.existsByCurrencyName(name)` OR `existsByCurrencyCode(code)` — throws `DuplicateKeyException` and logs a `FAILED` audit event if either exists.
2. Copies DTO fields onto a new `Currency` entity via `BeanUtils.copyProperties`.
3. Sets `createdBy` from the authenticated principal's full name (email as fallback).
4. Saves via `currencyRepository.save(...)`.
5. Logs `AuditEventType.CREATE / AuditEventStatus.SUCCESS`.

**Error responses:**

| Condition | HTTP status | Message |
|---|---|---|
| Duplicate name or code | 409 `DuplicateKeyException` | "Currency already exists" |
| Validation failure | 400 | Field-level constraint messages |

---

## PUT `/api/v1/currencies/{id}` — Update currency {#update}
changed
Updates an existing currency.

**Path param:** `id` (Long)  
**Request body:** `CurrencyRequest` (JSON, `@Valid`)

**Success response:** `200 OK`
```json
{ "message": "Currency updated successfully" }
```

**Business logic:**
1. Loads existing entity by `id` — throws `ApiException(NOT_FOUND)` if missing.
2. Stores old `currencyName` and `currencyCode` for audit diff.
3. If `currencyName` changed: checks `existsByCurrencyName(newName)` — throws `ApiException(CONFLICT)` if taken.
4. Copies DTO fields via `BeanUtils.copyProperties`, excluding `id`, `createdBy`, `createdAt`.
5. Sets `updatedBy` from authenticated principal.
6. Saves and logs changed fields as an audit diff map.

**Note:** The update duplicate check covers `currencyName` only. There is no explicit `existsByCurrencyCodeAndIdNot` check on the update path — a `currencyCode` can theoretically collide with another record's code during update.

**Error responses:**

| Condition | HTTP status |
|---|---|
| Currency not found | 404 |
| Duplicate name | 409 |
| Validation failure | 400 |

---

## DELETE `/api/v1/currencies/{id}` — Soft delete {#soft-delete}

Deactivates a currency.

**Path param:** `id` (Long)

**Success response:** `200 OK`
```json
{ "message": "Currency deactivated" }
```

**Business logic:**
1. Loads entity — throws `ApiException(NOT_FOUND)` if missing.
2. Sets `status = false`, `deletedBy` and `updatedBy` from authenticated principal.
3. Saves entity.
4. Logs `AuditEventType.DELETE / AuditEventStatus.SUCCESS` with `status` diff (`true → false`).

The record remains in the `currency` table with `status = false`.

---

## GET `/api/v1/currencies` — Get all (paginated) {#get-all}

Returns a paginated list of all currencies (active and inactive).

**Query parameters:**

| Param | Type | Default | Description |
|---|---|---|---|
| `page` | int | `0` | Zero-based page index |
| `size` | int | `10` | Page size |
| `sortBy` | String | `"id"` | Field to sort by |
| `direction` | String | `"ASC"` | `"ASC"` or `"DESC"` |

**Success response:** `200 OK`
```json
{
  "result": {
    "data": [ /* Currency[] */ ],
    "currentPage": 0,
    "totalElements": 5,
    "totalPages": 1
  },
  "message": "Currencies fetched successfully."
}
```

The frontend list component applies a client-side `status === true` filter after receiving the response.

---

## GET `/api/v1/currencies/search` — Search {#search}

Case-insensitive keyword search.

**Query parameters:**

| Param | Type | Required | Description |
|---|---|---|---|
| `searchValue` | String | Yes | Keyword to search |
| `page` | int | No (default `0`) | Page index |
| `size` | int | No (default `10`) | Page size |
| `sortBy` | String | No | Sort field |
| `direction` | String | No | `"ASC"` or `"DESC"` |

**JPQL query:**
```sql
SELECT c FROM Currency c WHERE
  LOWER(c.currencyName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
  LOWER(c.updatedBy)    LIKE LOWER(CONCAT('%', :keyword, '%'))
```

> Note: The search query includes `updatedBy` as a searchable field alongside `currencyName`. This means a search for a username may inadvertently return currencies last modified by that user. The `currencyCode` field is not included in the search — searching by code (e.g. "404") returns no results.

**Success response:** `200 OK` — same paginated `ApiResponse` structure as `/api/v1/currencies`.  
Message: `"No currency found with key word"` if empty.

---

## GET `/api/v1/currencies/{id}` — Get by ID {#get-by-id}

Returns a single currency by primary key.

**Path param:** `id` (Long)

**Success response:** `200 OK` — raw `Currency` entity.

**Error response:** `404` via `ApiException` if not found.

---

## Repository queries {#repository}

**Interface:** `CurrencyRepository extends JpaRepository<Currency, Long>`

| Method | Used by |
|---|---|
| `existsByCurrencyName(String)` | Duplicate check on create |
| `existsByCurrencyCode(String)` | Duplicate check on create |
| `findByCurrencyName(String)` | Available; not currently used in service |
| `findFirstByCurrencyNameIgnoreCase(String)` | Available; not currently used in service |
| `searchCurrenciesBy(String keyword, Pageable)` | Search endpoint |
| `findAll(Pageable)` | getAll endpoint |

---

## Audit logging {#audit}

All mutating operations call `AuditTrailProvider.log(...)` with:
- **Resource:** `"CURRENCY_CONFIGURATIONS"`
- **Event type:** `CREATE`, `UPDATE`, or `DELETE`
- **Status:** `SUCCESS` or `FAILED`
- **Changes map:** field-level diff on update (`from`/`to` pairs); `status` diff on delete.
- **Actor:** authenticated user's full name or email.

---

## Frontend service calls {#frontend}

Angular service: `ConfigshandlerService`  
Base URL field: `currency_url = environment.apiUrl + "/api/v1/currencies"`

| Service method | HTTP call |
|---|---|
| `getAllCurrencies(page, size, sortBy, sortDir)` | `GET /api/v1/currencies?page=&size=&sortBy=&sortDir=` |
| `searchAllCurrencies({page, size, sortBy, direction, searchValue})` | `GET /api/v1/currencies/search?searchValue=&...` |
| `createCurrency(payload)` | `POST /api/v1/currencies` |
| `updateCurrency(id, payload)` | `PUT /api/v1/currencies/{id}` |
| `deleteCurrency(id)` | `DELETE /api/v1/currencies/{id}` |
| `getCurrencyById(id)` | `GET /api/v1/currencies/{id}` |

---

## Known edge cases {#edge-cases}

1. **currencyName size mismatch:** UI enforces exactly 3 characters; backend `@Size(max=100)` allows up to 100. Direct API calls can create currencies with names longer than 3 characters.

2. **Update missing currencyCode duplicate check:** The update path checks for duplicate `currencyName` but not `currencyCode`. Two currencies can end up with the same code if the code is changed via a PUT request to match an existing one.

3. **Search does not cover currencyCode:** The JPQL search query covers `currencyName` and `updatedBy` only. Searching for a currency by its code (e.g. "404") returns no results.

4. **Search includes updatedBy:** A keyword that matches a user's name or email returns all currencies last modified by that user, regardless of currency name — likely unintended.

5. **Soft-delete visibility:** `/api/v1/currencies` returns all records regardless of status. The frontend applies a client-side `status === true` filter; direct API consumers see all records including deactivated currencies.
