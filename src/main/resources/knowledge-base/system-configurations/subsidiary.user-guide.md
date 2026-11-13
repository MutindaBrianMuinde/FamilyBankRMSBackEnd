---
module: System Configurations
feature: Subsidiary
doc_type: user_guide
doc_id: subsidiary-user-guide
version: 1
last_updated: 2026-08-12
---

# Subsidiary — User Guide

> System Configurations > Primary > Subsidiary

## Overview {#overview}

A **subsidiary** is the top-level organisational unit in ReconMaster. Every GL, module type, and reconciliation context belongs to a subsidiary. Before you can set up GL Maintenance, Module Types, or run reconciliations, at least one subsidiary must exist.

Each subsidiary has three identifiers:
- **Subsidiary Name** — full descriptive name (e.g. *Kenya Branch*).
- **Subsidiary Code** — a two-character alphanumeric code used internally to tag records (e.g. *54*).
- **Short Name** — a three-character abbreviation used in reports and labels (e.g. *KEN*).

Once created, a subsidiary stays active until it is deleted (deactivated). Deletion is soft — it hides the record but does not erase data.

---

## How to navigate to Subsidiary {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, look for the **system configurations** section heading (grey label).
3. Click **Primary** — a submenu expands beneath it.
4. Click **Subsidiary** in that submenu.

You land on the Subsidiaries list page.

---

## Viewing the list of subsidiaries {#list}

The list page shows all active subsidiaries in a table with columns:

| Column | What it shows |
|---|---|
| # | Row number |
| Subsidiary Name | Full name of the subsidiary |
| Subsidiary Code | Two-character code |
| Short Name | Three-character abbreviation |
| Status | Active / Inactive badge |

**Searching:** Type in the search box at the top of the table to filter subsidiaries by name, code, or short name. Results update automatically as you type.

**Pagination:** Use the pagination controls at the bottom to navigate pages. You can also change how many rows appear per page.

---

## Adding a new subsidiary {#add}

1. On the Subsidiaries list page, click **Add Subsidiary** (top-right of the table).
2. A dialog opens with a form. Fill in:
   - **Subsidiary Name** *(required)* — enter the full name of the subsidiary.
   - **Subsidiary Code** *(required)* — enter exactly **2 alphanumeric characters** (e.g. `54`, `KE`). The field enforces a two-character limit.
   - **Short Name** *(required)* — enter exactly **3 characters** (e.g. `KEN`, `USA`). The field enforces a three-character limit.
3. Click **Submit**.

A success message appears and the list refreshes with the new subsidiary.

**What can go wrong:**
- If the Subsidiary Code already exists, the system rejects the submission with an error — each code must be unique.
- All three fields are required; the Submit button stays disabled if any field is empty.

---

## Viewing a subsidiary's details {#view}

From the list page, click the **View** action (eye icon) on any row. You are taken to the subsidiary detail page, which shows:

- **Subsidiary Name**, **Subsidiary Code**, **Short Name**, **Created On** date.
- A **Modules** tab listing all Module Types linked to this subsidiary.
- A **Users** tab listing all user accounts in the system.

Use the **Back** button to return to the list.

---

## Editing a subsidiary {#edit}

You can edit from two places:

**From the list page:**
1. Click the **Edit** action (pencil icon) on the row you want to change.
2. The same dialog as "Add" opens, pre-filled with the current values.
3. Make your changes and click **Update**.

**From the detail page:**
1. Open the subsidiary (see Viewing a subsidiary's details above).
2. Click the **Edit** button at the top of the detail page.
3. The edit dialog opens — make changes and click **Update**.

**Constraints on edit:** The system checks that the updated code, name, and short name are not already in use by another subsidiary. If any duplicate is found, the update is rejected with an error message.

---

## Deleting (deactivating) a subsidiary {#delete}

> Deleting a subsidiary hides it from the list. It does **not** erase any historical data.

1. On the list page, click the **Delete** action (trash icon) on the row you want to remove.
2. A confirmation dialog appears: *"Are you sure you want to delete [name]? This action cannot be undone."*
3. Click **Delete** to confirm, or **Cancel** to go back.

After deletion the subsidiary disappears from the active list. Status is set to **Inactive**.

---

## Permissions {#permissions}

Your ability to see and use each action depends on the permissions assigned to your role:

| Action | Required permission |
|---|---|
| View list / search | VIEW_SUBSIDIARY |
| Add subsidiary | CREATE_SUBSIDIARY |
| Edit subsidiary | EDIT_SUBSIDIARY |
| Delete subsidiary | DELETE_SUBSIDIARY |
| Approve changes | APPROVE_SUBSIDIARY |
| Reject changes | REJECT_SUBSIDIARY |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
