---
module: System Configurations
feature: Upload File Configurations
doc_type: user_guide
doc_id: upload-file-configurations-user-guide
version: 1
last_updated: 2026-08-12
---

# Upload File Configurations — User Guide

> System Configurations > GL Configs > Upload File Configurations

## Overview {#overview}

**Upload File Configurations** define the metadata for each financial file that ReconMaster processes. A file configuration describes the file's name pattern, its type (CORE, THIRD_PARTY, SETTLEMENT, etc.), which side of a reconciliation it belongs to (source or destination), its extension, and whether it contains a date and balances.

Each file configuration is linked to a **GL Maintenance** record and optionally to a **Module Session** (for modules that operate in session-based periods). Downstream features — Global File Reader, Source Location, and Scheduler — reference file configurations by ID.

There is no approval workflow. Changes take effect immediately.

Before creating a file configuration you need:
- An existing **GL Maintenance** record (APPROVED and active).
- A **Module Session** (if the GL's module type requires sessions).

---

## How to navigate to Upload File Configurations {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading.
3. Click **GL Configs** — a submenu expands.
4. Click **Upload File Configurations** in that submenu.

You land on the file configurations list page.

Sidebar route: `/admin/configurations/file-configs`

---

## Viewing the list {#list}

| Column | What it shows |
|---|---|
| # | Row number |
| File Name | The configured file name or pattern |
| GL Account | The GL account name this file config is linked to |
| Source Type | Which side of reconciliation this file represents (SOURCE, DESTINATION, etc.) |
| File Extension | The expected file extension (.csv, .txt, .xlsx, etc.) |
| File Type | The business category (CORE, THIRDPARTY, BRIDGE, SETTLEMENT, CHARGES, COMMISSIONS, FLOAT) |
| Multiple Balances | Whether this file contains balances for multiple accounts (Yes / No badge) |
| Status | Active or Inactive badge |

**Row actions:**

| Action | What it does |
|---|---|
| View | Opens the file configuration detail page |
| Edit | Opens the edit form pre-filled with current values |
| Delete | Prompts confirmation then permanently removes the record |

**Searching:** A debounced search box (400 ms) filters by GL account name, GL number, statement account number, module name, or file name.

**Export:** An **Export to Excel** button downloads the current list.

---

## Adding a file configuration {#add}

1. Click **Add** (top-right).
2. Fill in the form.
3. Click **Submit**.

Navigate: route `/admin/configurations/file-configs/create-config`

### Form fields

| Field | Required | Description |
|---|---|---|
| **GL Account** | Yes | The GL Maintenance record this file belongs to. Searchable dropdown — only APPROVED and active GL records are shown. |
| **Session** | Conditional | Required when the selected GL's module type uses sessions. A Session dropdown appears automatically after selecting a GL that has sessions configured. |
| **File Name** | Yes | The file name or name pattern (max 100 characters). |
| **File Extension** | No | The expected file extension. Options: `.xml`, `.txt`, `.pdf`, `.xlsx`, `.xls`, `.csv`. |
| **File Type** | Yes | The business category: CORE, THIRDPARTY, BRIDGE, SETTLEMENT, CHARGES, COMMISSIONS, FLOAT. |
| **Source Type** | Yes | Which reconciliation side this file represents. See Source Type reference below. |
| **File Contains Date** | No | Toggle on if the file name or data includes a date (default: on). |
| **File Date Format** | Conditional | Required when File Contains Date is on. Searchable select of 20+ date format patterns (e.g., `yyyy-MM-dd`, `dd/MM/yyyy`). |
| **Multiple Balances** | No | Toggle on if this file contains balance rows for more than one account (default: on). Only valid when Source Type is SOURCE (and the module supports combined core files) or DESTINATION (and the module supports combined third-party files). |
| **Status** | No | Active or Inactive (default: Active). |

---

## Source Type reference {#source-types}

| Source Type | Meaning |
|---|---|
| SOURCE | The core / originating side of the reconciliation |
| DESTINATION | The third-party / receiving side |
| BRIDGE | An intermediary file joining two reconciliation legs |
| SETTLEMENT | A settlement file |
| COMMISSION | A commission or fee file |
| SUMMARY | A summary-level file |
| SWEEPING_SUMMARY | A summary file for sweep transactions |
| OTHER | Any other file role |
| REVENUE_COLLECTION | Revenue collection file |
| CUSTOM_REPORT | Custom report file |
| TAX_CODES | Tax code reference file |
| PRN_BREAKDOWN | Payment reference number breakdown file |

---

## Bulk upload {#bulk-upload}

Instead of adding configurations one by one, you can upload multiple file configs at once using an Excel template.

**Steps:**

1. Click **Bulk Upload** on the add/list page.
2. **Step 1 — Download template:** Click **Download Template** to get the Excel file. Move to step 2 when the download completes.
3. **Step 2 — Select file:** Fill in the template and click **Choose File**. Only `.xls` and `.xlsx` files are accepted.
4. **Step 3 — Upload:** Click **Upload** to submit. On success, you are redirected to the list page.

---

## Viewing a file configuration's details {#view}

Click **View** on a list row. The detail page opens.

**Header fields (two columns):**

| Left | Right |
|---|---|
| File Name | Source Type |
| GL Account | Extension |
| File Type | File Contains Date |
| Multiple Balances | Date Format (shown only when File Contains Date is Yes) |

**Tab — Source Locations:** Lists all Source Location records linked to this file configuration, with columns: Source Type, Path / URL, Status. Click **View** on a source location row to navigate to its detail page.

---

## Editing a file configuration {#edit}

Click **Edit** on a list row (or the Edit button on the detail page). The form opens pre-filled. All fields can be modified.

> Changing GL Account clears the Session field. If the new GL's module requires sessions, select a session from the refreshed dropdown.

Changes take effect immediately without approval.

If you navigate away with unsaved changes, a confirmation dialog warns you before leaving.

---

## Deleting a file configuration {#delete}

Click **Delete** on a list row and confirm. The record is permanently removed. Deletion is not reversible.

> Deleting a file configuration that is referenced by a Source Location, Scheduler, or Global File Reader configuration may cause referential integrity errors. Remove those dependent records first.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_FILE_CONFIGURATION |
| View details | VIEW_FILE_CONFIGURATION |
| Add / Edit configuration | EDIT_FILE_CONFIGURATION |
| Delete configuration | DELETE_FILE_CONFIGURATION |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
