---
module: System Configurations
feature: Status Classifications
doc_type: user_guide
doc_id: status-classifications-user-guide
version: 1
last_updated: 2026-08-12
---

# Status Classifications — User Guide

> System Configurations > Primary > Status Classifications

## Overview {#overview}

**Status Classifications** define the named outcomes that the reconciliation engine can assign to a transaction pair. Each classification is a named status (e.g., "Matched", "Unmatched", "Exception") together with a set of **conditions** that the engine evaluates to decide whether a pair belongs to that status.

Each Status Classification belongs to exactly one **Module Type** and has a numeric **priority** that controls evaluation order when multiple statuses apply.

Status Classifications use a **maker-checker approval workflow**. Every change — create, activate, deactivate, restore, or delete — requires approval by a second user before it takes effect. The user who requests a change cannot approve their own request.

Before creating a Status Classification you need:
- An existing **Module Type** to attach it to.

---

## How to navigate to Status Classifications {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading.
3. Click **Primary** — a submenu expands.
4. Click **Status Classifications** in that submenu.

You land on the Status Classifications list page.

---

## Viewing the list {#list}

The list is divided into four tabs by state:

| Tab | What it shows |
|---|---|
| **Active** | Classifications that are live and in use by the reconciliation engine |
| **Pending** | Classifications with a pending action (create, deactivate, restore, or delete) awaiting checker approval |
| **Inactive** | Classifications that have been deactivated |
| **Rejected** | Classifications whose last approval request was rejected |

**Table columns:**

| Column | What it shows |
|---|---|
| # | Row number |
| Status Name | The name of this classification |
| Module Type | The module it belongs to |
| Priority | Evaluation order (lower = evaluated first) |
| Carried Forward | Whether unmatched records carrying this status are rolled to the next period |
| Manual Matching | Whether records with this status can be manually matched |
| Requested By | The maker who requested the change |
| Reviewed By | The checker who approved or rejected (Pending/Rejected only) |
| Rejection Reason | The reason given on rejection (Rejected tab only) |
| Status | Current state badge |

**Filtering:**
- **Module Type** dropdown — filter the list to one module.
- **Search box** — filter by status name, condition fields, or other attributes (debounced 400 ms).

**Row actions:**

| Tab | Available actions |
|---|---|
| Active | View, Edit, Deactivate, Delete |
| Pending | View, Edit, Approve, Reject |
| Inactive | View, Edit, Restore, Delete |
| Rejected | View, Edit, Delete |

---

## Adding a Status Classification {#add}

1. On the list page, click **Add Status Classification**.
2. Complete the **2-step wizard**.
3. Click **Submit** on step 2.

The new record is saved in **Pending Activation** status and requires checker approval before the engine uses it.

### Step 1 — Status details

| Field | Required | Description |
|---|---|---|
| **Status Name** | Yes | A unique, descriptive name (max 100 characters) |
| **Reason** | Yes | The business reason or description for this status (max 500 characters) |
| **Priority** | Yes | Integer from 0–10. Lower number = evaluated first by the engine |
| **Module Type** | Yes | The module this status belongs to |
| **Carried Forward** | No | Toggle on if records with this status should roll over to the next reconciliation period |
| **Manual Matching** | No | Toggle on if records with this status can be manually matched by an operator |
| **Used to Process Other Statuses** | No | Toggle on if this status is referenced in condition logic of other statuses |

### Step 2 — Conditions

Conditions define the exact rule the engine uses to assign this status to a transaction pair. At least one condition is required.

For each condition:

| Field | Required | Description |
|---|---|---|
| **Sequence Order** | Yes | Evaluation order within the condition list |
| **Operation Type** | Yes | The type of comparison to perform (see Condition operation types below) |
| **Condition Category** | Yes | Which side(s) of the transaction to inspect (SOURCE, DESTINATION, or a VS comparison) |
| **Field A** | Yes | The primary column name |
| **Operator** | Conditional | The comparison operator; required for most operation types |
| **Field B** | Conditional | A second column name; required for VS (column-vs-column) operations |
| **Literal Value** | Conditional | A constant value to compare against; required for literal comparisons |

Use **Add Condition** to add more rows. Each saved condition appears in the conditions preview table below the form with Edit and Delete actions.

> The form auto-saves a draft to your browser's local storage as you fill it in. If you navigate away and return, the draft is restored.

---

## Condition operation types reference {#conditions}

### Operation types

| Operation Type | Description | Requires Operator | Requires Field B | Requires Literal Value |
|---|---|---|---|---|
| TEXT_EQUALS | Field A equals a literal value | No (fixed "==") | No | Yes |
| TEXT_NOT_EQUALS | Field A does not equal a literal value | No (fixed "!=") | No | Yes |
| TEXT_CONTAINS | Field A contains a literal value | No | No | Yes |
| TEXT_PREFIX | Field A starts with a literal value | No | No | Yes |
| TEXT_SUFFIX | Field A ends with a literal value | No | No | Yes |
| REGEX_PATTERN_MATCH | Field A matches a regular expression | Yes | No | Yes (the regex pattern) |
| AMOUNT_DIFF | Compares the numeric difference between two columns | Yes | Yes | Yes (tolerance) |
| DATE_COMPARISON | Compares a date column against another column or literal | Yes | Conditional | Conditional |
| NUMERIC_COMPARISON | Compares numeric columns against each other or a literal | Yes | Conditional | Conditional |

### Condition categories

| Category | What is inspected |
|---|---|
| SOURCE | A column on the source-side record |
| DESTINATION | A column on the destination-side record |
| SOURCE_VS_SOURCE | Two columns both on the source side |
| DESTINATION_VS_DESTINATION | Two columns both on the destination side |
| SOURCE_VS_DESTINATION | One column on the source side vs one on the destination side |

---

## Approving or rejecting a Status Classification {#approve-reject}

On the **Pending** tab, click the **Approve** or **Reject** action on a row.

- **Approve** — the record transitions to the next appropriate active state (Active, Inactive, or is permanently deleted if pending deletion).
- **Reject** — enter a rejection reason; the record moves to the Rejected tab or reverts to its previous state.

> A user cannot approve a record they themselves created or changed.

---

## Viewing a Status Classification's details {#view}

Click the **View** action (eye icon) on any row. The detail page shows:

**Left column:** Status Name, Priority.
**Right column:** Module, Created On.

**Toggles:** Carried Forward, Manual Matching, Used in Other Statuses.

**Reason field.**

**Conditions tab:** A table listing all conditions with columns — Operation Type, Category, Field A, Operator, Field B, Literal Value.

---

## Editing a Status Classification {#edit}

1. Click the **Edit** action on the list page.
2. The 2-step wizard opens pre-filled with current values.
3. Modify any field or condition and click **Submit**.

Editing an Active or Inactive classification resets it to **Pending** and requires re-approval.

---

## Deactivating a Status Classification {#deactivate}

On the **Active** tab, click **Deactivate** on a row and confirm. The record moves to Pending status (Pending Deactivation) and requires checker approval. Once approved, it becomes Inactive.

Deactivated classifications are no longer used by the reconciliation engine.

---

## Restoring a Status Classification {#restore}

On the **Inactive** tab, click **Restore** on a row and confirm. The record moves to Pending status (Pending Restoration) and requires checker approval. Once approved, it becomes Active.

---

## Deleting a Status Classification {#delete}

Click the **Delete** action on a row and confirm. Depending on the current tab:

- **Active tab Delete** — marks the record as Pending Deletion. Checker approval permanently removes it.
- **Inactive / Rejected tab Delete** — removes the record permanently without approval.

Deletion is not reversible once approved or when done directly.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_STATUS_CLASSIFICATION |
| Add status classification | CREATE_STATUS_CLASSIFICATION |
| Edit status classification | EDIT_STATUS_CLASSIFICATION |
| Delete / Deactivate / Restore | DELETE_STATUS_CLASSIFICATION |
| Approve / Reject | APPROVE_STATUS_CLASSIFICATION |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
