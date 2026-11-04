---
module: System Configurations
feature: File Configurations
doc_type: user_guide
doc_id: file-configurations-user-guide
version: 1
last_updated: 2026-08-12
---

# File Configurations — User Guide

> System Configurations > Primary > File Configurations

## Overview {#overview}

**File Configurations** define the files that feed into a reconciliation run. Each File Configuration belongs to a GL account and describes one file that the reconciliation engine expects: what the file is called, what type of data it carries, what format its date is in, and where the data comes from relative to the reconciliation.

Before creating a File Configuration you need:
- An **approved and active GL account** to attach it to.
- If the GL's Module Type uses sessions, you also need a **session** selected.

---

## How to navigate to File Configurations {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading.
3. Click **Primary** — a submenu expands.
4. Click **File Configurations** in that submenu.

You land on the File Configurations list page.

---

## Viewing the list of File Configurations {#list}

The list page shows all File Configurations in a table with columns:

| Column | What it shows |
|---|---|
| # | Row number |
| File Name | The name of the file configuration |
| GL Account | The GL account this file belongs to |
| Source Type | Whether this file is the SOURCE, DESTINATION, or another role |
| File Extension | The expected file extension (.xml, .csv, .xlsx, etc.) |
| File Type | Badge: CORE, THIRDPARTY, BRIDGE, SETTLEMENT, CHARGES, COMMISSIONS, or FLOAT |
| Multiple Balances | Badge: Yes or No |
| Status | Active / Inactive badge |

**Searching:** Type in the search box to filter by GL account name, GL number, statement account number, module name, or file name.

**Pagination:** Use the pagination controls at the bottom to navigate pages.

**Bulk import:** Use the **Import** button to upload multiple file configurations via an Excel file. Click **Download Template** first to get the correct format.

---

## Adding a new File Configuration {#add}

1. On the File Configurations list page, click **Add** (top-right of the table).
2. The add form opens. Fill in the required fields.

### Required fields

| Field | Description |
|---|---|
| **File Name** | A descriptive name for this file (max 100 characters) |
| **File Extension** | The expected file extension: `.xml`, `.txt`, `.pdf`, `.xlsx`, `.xls`, or `.csv` |
| **File Type** | The category of this file — see File Type values below |
| **Source Type** | The role this file plays in the reconciliation — see Source Type values below |
| **GL Account** | Search and select the approved, active GL account this file belongs to |

### Conditional fields

| Field | When it appears | Description |
|---|---|---|
| **Session** | Only when the GL's Module Type has sessions enabled | Select the session (e.g. morning, afternoon) this file applies to |
| **Date Format** | Only when **File Contains Date** is turned on | The date pattern used in the file name (e.g. `yyyy-MM-dd`) |

### Optional toggles

| Toggle | Default | Description |
|---|---|---|
| **File Contains Date** | On | Turn off if the file name does not include a date |
| **Multiple Balances** | On | Indicates the file carries more than one balance entry. Only valid for SOURCE and DESTINATION source types on modules configured for combined files |

3. Click **Submit** to save.

---

## File Type values {#file-types}

| File Type | Meaning |
|---|---|
| **CORE** | Core banking file (internal system transactions) |
| **THIRDPARTY** | Third-party file (external system transactions) |
| **BRIDGE** | Bridge file linking source to destination |
| **SETTLEMENT** | Settlement processing file |
| **CHARGES** | Charges file |
| **COMMISSIONS** | Commission entries file |
| **FLOAT** | Float balance file |

---

## Source Type values {#source-types}

| Source Type | Role in reconciliation |
|---|---|
| **SOURCE** | The primary source-side file |
| **DESTINATION** | The primary destination-side file |
| **BRIDGE** | A bridge/linking file |
| **SETTLEMENT** | Settlement data file |
| **COMMISSION** | Commission entries |
| **SUMMARY** | Summary-level balances |
| **SWEEPING_SUMMARY** | Sweeping summary data |
| **REVENUE_COLLECTION** | Revenue collection file |
| **CUSTOM_REPORT** | Custom report format |
| **TAX_CODES** | Tax code reference file |
| **PRN_BREAKDOWN** | PRN breakdown detail file |
| **OTHER** | Any other file role |

---

## Viewing a File Configuration's details {#view}

From the list page, click the **View** action (eye icon) on any row. The detail page shows:

- **File Name**, **GL Account**, **File Type**, **Multiple Balances** (left column).
- **Source Type**, **Extension**, **File Contains Date**, **Date Format** (right column).
- A **Source Locations** tab listing all File Source records associated with this file configuration (source type, path/URL, status). Click **View** on a source location row to open its detail.

From the detail page you can also **Edit** the File Configuration.

---

## Editing a File Configuration {#edit}

1. Click the **Edit** action on the list page, or the **Edit** button on the detail page.
2. The edit form opens pre-filled with the current values.
3. Make changes and click **Update**.

All fields can be changed on edit. Changing the GL account re-evaluates session and multiple-balances requirements for the new GL's Module Type.

---

## Deleting a File Configuration {#delete}

1. On the list page, click the **Delete** action (trash icon) on the row.
2. Confirm in the dialog.

Deletion permanently removes the File Configuration record.

---

## Bulk importing File Configurations {#bulk-import}

To create multiple File Configurations at once:

1. Click **Download Template** to download the Excel template with the required columns.
2. Fill in the template with your file configuration data.
3. Click **Import** and upload the completed file (`.xls` or `.xlsx` only).
4. The system processes the file and reports how many configurations were created and how many failed.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_FILE_CONFIGURATION |
| Add file configuration | CREATE_FILE_CONFIGURATION |
| Edit file configuration | EDIT_FILE_CONFIGURATION |
| Delete file configuration | DELETE_FILE_CONFIGURATION |
| Bulk import | CREATE_FILE_CONFIGURATION |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
