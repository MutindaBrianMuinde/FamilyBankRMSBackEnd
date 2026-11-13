---
module: System Configurations
feature: Module Types
doc_type: user_guide
doc_id: module-types-user-guide
version: 1
last_updated: 2026-08-12
---

# Module Types — User Guide

> System Configurations > Primary > Module Types

## Overview {#overview}

A **Module Type** is the central configuration entity in ReconMaster. It defines one reconciliation or settlement context — the combination of subsidiary, recon type, process type, and feature flags that govern how that context behaves. GL accounts, matching rules, and status classifications all belong to a Module Type.

Every reconciliation run is anchored to a Module Type. Before you can configure GL accounts or matching rules, the Module Type must exist.

Key identifiers on a Module Type:
- **Module Name** — a descriptive label (letters, numbers, spaces, underscores, hyphens).
- **Recon Type** — the reconciliation category (e.g. MOBILE, CARDS, NOSTROS, ATM, BRANCH).
- **Process Type** — either **RECONCILIATION** or **SETTLEMENT**.
- **Subsidiary** — the organisational unit this module belongs to.

In addition, a Module Type carries a set of boolean feature flags that switch on or off specific reconciliation behaviours (many-to-many matching, variance checks, sessions, posting, etc.).

---

## How to navigate to Module Types {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading (grey label).
3. Click **Primary** — a submenu expands.
4. Click **Module Types** in that submenu.

You land on the Module Types list page.

---

## Viewing the list of Module Types {#list}

The list page shows all Module Types in a table with columns:

| Column | What it shows |
|---|---|
| # | Row number |
| Module Name | The module's descriptive name |
| Process Type | RECONCILIATION or SETTLEMENT |
| Recon Type | The reconciliation category |
| Status | Active / Inactive badge |

**Searching:** Type in the search box to filter by module name. Results update as you type.

**Pagination:** Use the pagination controls at the bottom to navigate pages.

---

## Adding a new Module Type {#add}

1. On the Module Types list page, click **Add** (top-right of the table).
2. You are taken to the add form. Fill in the required fields and configure the feature flags.

### Required fields

| Field | Description |
|---|---|
| **Module Name** | A unique name for the module. Allowed characters: letters, numbers, spaces, underscores, hyphens. |
| **Process Type** | Select **RECONCILIATION** or **SETTLEMENT**. |
| **Recon Type** | Select the reconciliation category that applies (MOBILE, CARDS, NOSTROS, ATM, BRANCH, FLOAT, PESALINK, etc.). |
| **Subsidiary** | Search and select the subsidiary this module belongs to. Only active subsidiaries appear. |

### Feature flags

The form includes a set of toggles. Turn each on or off depending on the reconciliation behaviour required:

| Flag | What it does when enabled |
|---|---|
| Third Party Combined Files | The GL uses a single combined file for third-party transactions |
| Core Combined Files | The GL uses a single combined file for core transactions |
| Many-to-Many Matching (Auto) | Enables automatic many-to-many transaction matching |
| Bypass Normal Matching | Skips standard matching; only runs after many-to-many matching |
| Many-to-Many (Manual) | Allows analysts to perform many-to-many matching manually |
| Open Manual Matching | Allows manual matching to be opened for this module |
| Skip Balance Carry Forward | Disables carrying forward the closing balance to the next period |
| GL Number Match With Statement Account | Matches using the GL account number against the statement account |
| Variance Check | Enables balance variance checking after matching |
| Post Variance Check | Posts variance entries after the check runs |
| Has Source Balance | The source file carries a balance figure |
| Has Destination Balance | The destination file carries a balance figure |
| Auto Posting | Automatically posts matched entries |
| Posting File | A separate posting file is generated |
| Bridge File | A bridge file is used to link source and destination |
| Credit Amortization | Enables credit amortization processing |

### Sessions (conditional)

Enable **Has Sessions** to configure time-based sessions within the reconciliation day (e.g. morning, afternoon, end-of-day cuts). When enabled:
- Add between **2 and 3 sessions**.
- Each session requires a **Session Name** (unique) and is automatically assigned a sequential order.
- Session names and orders must be unique.

3. Click **Submit** to save.

---

## Viewing a Module Type's details {#view}

From the list page, click the **View** action (eye icon) on any row. The detail page shows:

- **Module Name**, **Recon Type**, **Process Type**, **Subsidiary**.
- All feature flags with their current on/off state.
- Three tabs:
  - **GL Accounts** — all GL accounts linked to this module (GL name, GL number, statement account, status).
  - **Matching Rules** — matching rules defined for this module (rule name, source column, destination column, operator, status).
  - **Status Classifications** — status classifications linked to this module (status name, priority, reason, active flag).

From the detail page you can also **Edit** the module or **Export** it (see below).

---

## Editing a Module Type {#edit}

1. From the list page, click the **Edit** action on the row, or from the detail page click the **Edit** button.
2. You are taken to the edit form, pre-filled with current values.
3. Make changes and click **Update**.

All fields and feature flags can be changed. If sessions were previously configured, you can update session names or add/remove sessions (still subject to the 2–3 session limit).

---

## Deleting (deactivating) a Module Type {#delete}

> Deleting a Module Type sets it to Inactive. All linked GL accounts, matching rules, and reconciliation history are preserved.

1. On the list page, click the **Delete** action (trash icon) on the row.
2. Confirm the action in the dialog that appears.

The module no longer appears in the active list after deletion.

**Permanent (hard) delete:** From the detail page, an authorised user can permanently delete a module and all its children (GL accounts, matching rules, configurations, etc.). This action is irreversible — use with caution.

---

## Exporting and importing a Module Type {#export-import}

### Export

From the Module Type detail page, click **Export**. A JSON file is downloaded containing the module and all its associated configuration: GL accounts, file configurations, matching rules, balance rules, summary configurations, status classifications, and more. This file can be used to replicate the configuration in another environment.

### Import

From the list page (or via an authorized interface), upload a previously exported JSON file. The system reads the JSON and creates the module with all its children in one operation.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_MODULE_TYPE |
| Add module type | CREATE_MODULE_TYPE |
| Edit module type | EDIT_MODULE_TYPE |
| Delete (soft) module type | DELETE_MODULE_TYPE |
| Hard delete module type | HARD_DELETE_MODULE_TYPE |
| Export module type | EXPORT_MODULE_TYPE |
| Approve changes | APPROVE_MODULE_TYPE |
| Reject changes | REJECT_MODULE_TYPE |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
