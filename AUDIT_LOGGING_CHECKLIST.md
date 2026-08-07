# Audit Logging Checklist

Reference guide for consistent audit logging across the ReconMaster application.

---

## eventType Naming Convention

| Status      | eventType suffix                                                         |
| ----------- | ------------------------------------------------------------------------ |
| **SUCCESS** | Past tense: `_CREATED`, `_MODIFIED`, `_DELETED`, `_VIEWED`, `_ACTIVATED` |
| **FAILURE** | Action form: `_CREATION`, `_UPDATE`, `_DELETION`, `_VIEW`, `_ACTIVATION` |

Examples:

- Success create: `CURRENCY_CREATED`
- Failure create: `CURRENCY_CREATION`
- Success update: `CURRENCY_MODIFIED`
- Failure update: `CURRENCY_UPDATE`
- Success delete: `CURRENCY_DELETED`
- Failure delete: `CURRENCY_DELETION`
- Success view: `CURRENCY_VIEWED`
- Failure view: `CURRENCY_VIEW`

---

## Operation Rules

| Operation               | resourceId                | metadata                                              | before/after overload |
| ----------------------- | ------------------------- | ----------------------------------------------------- | --------------------- |
| **CREATE**              | `entity_` + id            | Full entity data snapshot                             | No                    |
| **UPDATE**              | `entity_` + id            | Workflow context only (draftId, approvalAction, etc.) | Yes                   |
| **DELETE**              | `entity_` + id            | Full entity data snapshot (for rollback)              | No                    |
| **VIEW (single)**       | `entity_` + id            | null                                                  | No                    |
| **VIEW (list)**         | null                      | null                                                  | No                    |
| **FAILURE**             | `entity_` + id (if known) | null                                                  | No                    |
| **ACTIVATE/DEACTIVATE** | `entity_` + id            | null                                                  | Yes                   |
| **APPROVE/REJECT**      | `entity_` + id            | Approval context (entityId, approvalStatus, etc.)     | No                    |

---

## Field Guidelines

### resourceId Format

- Always use prefix: `user_123`, `role_456`, `policy_789`, `recon_20458`
- Never just the raw id: ~~`123`~~, ~~`"role_create_409"`~~

### resource Field

- Entity type only: `"User"`, `"Role"`, `"Policy"`, `"Permission"`
- Never module names: ~~`"User Management"`~~, ~~`"Role Management"`~~

### Activity Messages

- Human-readable and context-specific
- Good: `"Role 'RECONCILER' activated"`
- Good: `"User john@example.com created and submitted for approval"`
- Bad: ~~`"Failed to update role with id 5. Role is not active."`~~
- Use colons (:) or commas, never em-dashes (—)

---

## Code Patterns

### CREATE - Full entity snapshot in metadata

```java
auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ENTITY_CREATED",
        String.format("Entity '%s' created and submitted for approval", entity.getName()),
        "Entity", "entity_" + entity.getId(), entity.getName(), Map.of(
                "entityId", entity.getId(),
                "name", entity.getName(),
                "description", entity.getDescription() != null ? entity.getDescription() : "",
                "status", entity.getStatus(),
                "approvalStatus", entity.getApprovalStatus().name()
        ));
```

### UPDATE - Before/after overload with workflow metadata

```java
// 1. Capture BEFORE state
Entity before = new Entity();
before.setId(entity.getId());
before.setName(entity.getName());
// ... copy all relevant fields

// 2. Apply changes and create AFTER state
Entity after = new Entity();
after.setId(entity.getId());
after.setName(newName);
// ... set new values

// 3. Workflow metadata only (NOT field changes - auto-diff handles that)
Map<String, Object> meta = new HashMap<>();
meta.put("draftId", draft.getId());
meta.put("approvalAction", "UPDATE_SUBMITTED");
meta.put("requiresApproval", true);

// 4. Log with before, after, meta
auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ENTITY_MODIFIED",
        String.format("Entity '%s' updated and submitted for approval", entity.getName()),
        "Entity", "entity_" + entity.getId(), entity.getName(),
        before, after, meta);
```

### DELETE - Full entity snapshot in metadata for rollback

```java
// Capture full state before deletion
Map<String, Object> deletedState = new HashMap<>();
deletedState.put("entityId", entity.getId());
deletedState.put("name", entity.getName());
deletedState.put("description", entity.getDescription() != null ? entity.getDescription() : "");
deletedState.put("status", entity.getStatus());
// ... all relevant fields

// Perform deletion
repository.delete(entity);

// Log with full state
auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ENTITY_DELETED",
        String.format("Entity '%s' deleted", entity.getName()),
        "Entity", "entity_" + entity.getId(), entity.getName(), deletedState);
```

### VIEW (single) - Null metadata

```java
auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ENTITY_VIEWED",
        String.format("Entity '%s' viewed", entity.getName()),
        "Entity", "entity_" + entity.getId(), entity.getName(), (Map<String,Object>) null);
```

### VIEW (list) - Null resourceId and metadata

```java
auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ENTITY_VIEWED",
        String.format("Entities list viewed: %d records", page.getTotalElements()),
        "Entity", null, null, (Map<String,Object>) null);
```

### FAILURE - Null metadata

```java
auditEvent.log(AuditCategory.SECURITY, AuditSeverity.WARNING, AuditStatus.FAILURE, "ENTITY_CREATED",
        String.format("Entity creation failed: entity with name '%s' already exists", name),
        "Entity", null, name, (Map<String,Object>) null);
```

### ACTIVATE/DEACTIVATE - Before/after overload, null metadata

```java
// Capture before state
Entity before = new Entity();
before.setId(entity.getId());
before.setName(entity.getName());
before.setStatus(entity.getStatus());

// Apply change
entity.setStatus(1);
repository.save(entity);

// Capture after state
Entity after = new Entity();
after.setId(entity.getId());
after.setName(entity.getName());
after.setStatus(entity.getStatus());

auditEvent.log(AuditCategory.SECURITY, AuditSeverity.INFO, AuditStatus.SUCCESS, "ENTITY_ACTIVATED",
        String.format("Entity '%s' activated", entity.getName()),
        "Entity", "entity_" + entity.getId(), entity.getName(),
        before, after, (Map<String,Object>) null);
```

---

## Additional Rules

1. **Never use em-dashes (—)** - Use colons (:) or regular hyphens (-)
2. **Leave commented code untouched** - Don't remove or modify existing comments
3. **Always compile after changes** - Run `./gradlew compileJava` to verify
4. **Audit ALL operations** - Creates, updates, deletes, views (single and list), failures
5. **Replace old auditTrail** implementations with our new audit events

---

## AuditEventService Method Signatures

```java
// Basic log (no diff)
void log(AuditCategory, AuditSeverity, AuditStatus, eventType, activity,
         resource, resourceId, resourceName, metadata)

// With before/after (auto-diff)
void log(AuditCategory, AuditSeverity, AuditStatus, eventType, activity,
         resource, resourceId, resourceName, before, after, metadata)

// With ignore fields for diff
void log(AuditCategory, AuditSeverity, AuditStatus, eventType, activity,
         resource, resourceId, resourceName, before, after, ignoreFields, metadata)
```
