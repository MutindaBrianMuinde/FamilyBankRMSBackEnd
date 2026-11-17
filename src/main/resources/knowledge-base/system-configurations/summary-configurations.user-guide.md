---
module: System Configurations
feature: Summary Configurations
doc_type: user_guide
doc_id: summary-configurations-user-guide
version: 1
last_updated: 2026-08-12
---

# Summary Configurations — User Guide

> System Configurations > Summary Configurations

## Overview {#overview}

**Summary Configurations** define how ReconMaster computes and presents the reconciliation summary report for each module. A summary configuration tells the system which balances to display, which transaction statuses to include, how to perform arithmetic calculations across those sources, and how to lay out the output Excel sheet.

Each configuration is linked to a **Module Type** and optionally to specific **GL Maintenance** records (for modules that have multiple GLs). After reconciliation runs, the summary file is downloadable directly from the Reconciliation screen using the parameters defined here.

There is no approval workflow. Changes take effect immediately on save.

Before creating a summary configuration you need:
- An existing **Module Type** with at least one active GL Maintenance record.
- **Recon Status** records configured for the module (used when selecting statuses to include).

---

## How to navigate to Summary Configurations {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, find the **system configurations** section heading.
3. Click **Summary Configurations**.

You land on the summary configurations list page.

Sidebar route: `/admin/configurations/summary`

---

## Viewing the list {#list}

| Column | What it shows |
|---|---|
| # | Row number |
| Module Name | The module type this summary configuration belongs to |
| Scope | Summary scope label — `General`, `Per GL`, `General - Per Branch`, `General - Accumulated`, etc. |
| Created By | User who created the record |
| Created At | Creation timestamp |
| Status | Active or Inactive badge |

**Module filter:** A dropdown above the list lets you filter by module type. Selecting a module shows only configurations for that module.

**Row actions:**

| Action | Required permission | What it does |
|---|---|---|
| View | VIEW_SUMMARY_CONFIGURATION | Opens the configuration detail page |
| Edit | EDIT_SUMMARY_CONFIGURATION | Opens the edit form pre-filled with current values |
| Delete | DELETE_SUMMARY_CONFIGURATION | Prompts confirmation then permanently removes the record |

**Adding:** Click **Add Summary Config** (top-right) to open the creation wizard.

---

## Adding a summary configuration {#add}

The add form is a 5-step wizard. Use **Next** and **Back** buttons to move between steps. A draft is automatically saved to your browser so the form survives page refreshes.

### Step 1 — Module & Scope {#step-1}

| Field | Required | Description |
|---|---|---|
| **Module Type** | Yes | The module this configuration belongs to. Only active module types are listed. |
| **Summary Scope** | Conditional | Shown when the selected module has more than one active GL. Options: `GENERAL` (all GLs combined) or `PER_GL` (per individual GL). Defaults to `GENERAL`. |
| **GL Account(s)** | Conditional | Shown only when Summary Scope = `PER_GL`. Multi-select of GL accounts belonging to the module. At least one must be selected. A **Select All** toggle is available. |
| **Branch Mode** | Conditional | Shown only for `BRANCH`-type modules. Options: `ACCUMULATED` (all branches combined) or `PER_BRANCH` (one section per branch in the output). Defaults to `ACCUMULATED`. |

> A module can have at most one summary configuration per scope+branchMode combination. If a GENERAL+ACCUMULATED config already exists, creating another GENERAL+ACCUMULATED config for the same module is rejected. PER_GL configs are further constrained so the same GL cannot appear in two separate PER_GL configs under the same branch mode.

---

### Step 2 — Display Columns {#step-2}

Configure which transaction-level columns appear in each status section of the summary Excel output.

For each column, choose:
- **Type:** `Field` (a standard transaction field) or `Template` (a custom expression).
- **Header Label:** The column heading shown in the Excel file.
- **Field:** The transaction field to display (e.g., `rrn`, `tranDate`, `tranAmount`).

Columns can be reordered by dragging and are applied to all status sections unless overridden per-status with the **Split Credits/Debits** option.

---

### Step 3 — Balances {#step-3}

Add the balance rows that appear in the summary. Each balance entry has:

| Field | Required | Description |
|---|---|---|
| **Balance Type** | Yes | What the balance represents. Standard options include Closing Balance, Opening Balance, and `CUSTOM_BALANCE`. |
| **From** | Yes | Which side of reconciliation to source the balance from: SOURCE, DESTINATION, SWEEPING_SUMMARY, or REVENUE_COLLECTION. For `CUSTOM_BALANCE`, options are CALCULATION or FILE. |
| **Balance Name** | Conditional | Required for `CUSTOM_BALANCE` type. A unique label for the custom balance used in calculations. |
| **Calculation** | Conditional | Required for `CUSTOM_BALANCE` where **From** = CALCULATION. Build the expression by clicking available value tokens and arithmetic operators. |

You can toggle **Include Balances** off to skip this section entirely.

Duplicate balance entries (same type + from combination, or same custom balance name) are rejected.

---

### Step 4 — Statuses {#step-4}

Add the transaction status sections to include in the summary. Each entry has:

| Field | Required | Description |
|---|---|---|
| **Status** | Yes | A Recon Status configured for this module. Special options: `Charge` (if the module has a variance charge flag) and `No-Movement` (for credit amortization modules). |
| **From** | Yes | Which side to pull status-matched transactions from: SOURCE or DESTINATION. |
| **Include Pending** | No | Include pending (unmatched) transactions in the section count/amount. |
| **Outstanding Only** | Conditional | Available when Include Pending is on. Show only outstanding pending items. |
| **Include Charges** | No | Add a charge amount column to this section. |
| **Charge Mode** | Conditional | When Include Charges is on: `Related Transactions` (linked charge records) or `Inline Column` (a field on each transaction row). |
| **Inline Charge Field** | Conditional | Required when Charge Mode = Inline Column. The field name containing the charge amount. |
| **Split Credits/Debits** | No | Separate credit and debit transaction rows into distinct columns with individual display column sets. |
| **Charge Basis** | Conditional | Required when Status = Charge. Select the basis status (Match or another configured status) that Charge transactions are derived from. |
| **Amount Field** | No | Choose between Tran Amount (default) or Original Amount for this section's totals. |

You can toggle **Include Statuses** off to skip this section entirely. At least one of Balances or Statuses must be enabled before proceeding to Step 5.

---

### Step 5 — Calculations {#step-5}

Define arithmetic calculations that combine balances and status amounts into summary values (e.g., difference, variance).

Two builder modes are available:

| Mode | Description |
|---|---|
| **Worksheet** | A grid of cells (columns A–F, 150 rows) where each cell can hold a source value, formula, label section, or derived value. Cells are positioned like a spreadsheet. |
| **Grouped Builder** | A tree-based expression editor where you build nested arithmetic expressions (using sources as leaves and +/−/×/÷ as operators) and assign a result name to each step. |

Each calculation step produces a **Result Name** (also called `computed_name`) that becomes a selectable source for subsequent calculations. Duplicate result names are rejected on save.

**Worksheet cell kinds:**
- `source` — pulls a named balance or status value.
- `formula` — a text formula string.
- `section` — a label/header row.
- `derived` — derives a value from another cell using an operator (plus, minus, multiple, divide).
- `empty` — no content.

**Header Rows:** Above the calculation section, you can configure header rows (label + static value, or a field/balance/calculation reference) that appear at the top of the generated Excel file. Header orientation can be set to **HORIZONTAL** (default) or **VERTICAL**.

Click **Submit** on Step 5 to save. The wizard validates that:
- At least one worksheet item (section, value, or calculation) exists.
- No duplicate output/result names exist across the computation tree.
- All derived worksheet cells have a valid `derived::` payload.

---

## Viewing a summary configuration's details {#view}

Click **View** on a list row. The detail page shows:

**Header fields (two columns):**

| Left | Right |
|---|---|
| Module Type | Created At |
| Created By | Status |

**Tabs:**

| Tab | Columns shown |
|---|---|
| Balances | Type, Source |
| Statuses | Status By, From |
| Display Columns | Type, Header Label, Transaction Field, Preview |
| Calculations | Step, Calculation expression, Result Name |

An **Edit** button navigates to the edit form.

---

## Editing a summary configuration {#edit}

Click **Edit** on a list row or on the detail page. The same 5-step wizard opens pre-filled with the stored values.

All fields can be modified. Changing the Module Type, Scope, or Branch Mode triggers the uniqueness check — if the new combination already exists, the save is rejected.

Changes take effect immediately without approval.

A confirmation dialog warns you if you navigate away with unsaved changes.

---

## Deleting a summary configuration {#delete}

Click **Delete** on a list row and confirm. The record is permanently removed. Deletion is not reversible.

> Deleting a summary configuration removes all calculation, balance, and status definitions stored with it. The related module type and GL records are not affected.

---

## Downloading the summary Excel file {#download}

The summary Excel download is available from the **Reconciliation** screen (not from this configuration list). The download uses the configuration stored here to produce the report.

The generated file name follows the pattern:
- With branch filter: `branch_{code}_Summary_{date}_Module_{name}.xlsx`
- Per-GL layout: `Summary_PerGL_{date}_Module_{name}.xlsx`
- Default: `Summary_{date}_Module_{name}.xlsx`

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list | VIEW_SUMMARY_CONFIGURATION |
| View details | VIEW_SUMMARY_CONFIGURATION |
| Add / Edit configuration | EDIT_SUMMARY_CONFIGURATION |
| Delete configuration | DELETE_SUMMARY_CONFIGURATION |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
