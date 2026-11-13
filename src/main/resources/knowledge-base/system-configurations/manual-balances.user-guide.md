---
module: System Configurations
feature: Manual Balances
doc_type: user_guide
doc_id: manual-balances-user-guide
version: 1
last_updated: 2026-08-12
---

# Manual Balances — User Guide

> System Configurations > Primary > Manual Balances

## Overview {#overview}

**Manual Balances** allow authorised users to manually enter opening and closing balances for a GL account on a specific reconciliation date, without relying on an automated file feed. This is useful when a source file is unavailable or when a balance must be pre-populated before reconciliation runs.

Manual Balances follow a **maker-checker approval workflow**:

1. A **maker** creates or edits a balance — it is saved in **PENDING** status.
2. A **checker** reviews the pending record and either **Approves** (activates it) or **Rejects** (with a rejection reason).
3. Only approved balances are visible to the reconciliation engine.

Editing a previously approved or rejected balance resets it back to PENDING, requiring re-approval.

Before creating a Manual Balance you need:
- An existing **GL Maintenance** record for the GL account.
- An existing **Module Type** linked to that GL.

---

## How to navigate to Manual Balances {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading.
3. Click **Primary** — a submenu expands.
4. Click **Manual Balances** in that submenu.

You land on the Manual Balances list page.

---

## Viewing the list {#list}

The list is divided into three tabs by approval status:

| Tab | What it shows |
|---|---|
| **Pending** | Records awaiting approval or rejection |
| **Approved** | Records approved by a checker |
| **Rejected** | Records rejected by a checker |

Status cards at the top of the page show the count for each status.

**Table columns:**

| Column | What it shows |
|---|---|
| # | Row number |
| GL Account | The GL account number |
| GL Name | The GL account name |
| Module | The module type this balance belongs to |
| Source Type | SOURCE, DESTINATION, or the custom source name (for OTHER type) |
| Recon Date | The reconciliation date the balance applies to |
| Opening Balance | Opening balance amount |
| Closing Balance | Closing balance amount |
| Session | Shown only when records have session names |
| Branch | Branch (shown on branch-type modules) |
| Currency | Currency (shown on branch-type modules) |
| Requested By | The user who created the balance |
| Approved By | The checker who approved or rejected (Approved and Rejected tabs only) |
| Rejection Reason | The reason given on rejection (Rejected tab only) |
| Status | Approval badge (Pending / Approved / Rejected) |

**Filtering:**
- **Module Type** dropdown — filter the list to one module.
- **Search box** — filter by GL account, GL name, or module name (debounced 400 ms).

**Pagination:** Controls at the bottom of the table (default 10 items per page).

**Row actions on the Pending tab:**
- View, Edit, Delete, Approve, Reject.

**Row actions on Approved / Rejected tabs:**
- View, Edit, Delete.

---

## Adding a Manual Balance {#add}

1. On the list page, click **Add Manual Balance** (top-right of the table).
2. Fill in the form fields (see below).
3. Click **Submit**.

The new record is saved with **PENDING** approval status and awaits checker action.

**Form fields:**

| Field | Required | Description |
|---|---|---|
| **Module Type** | Yes | Select the module. Loading this field populates the GL account search and the Branch dropdown. |
| **GL Account** | Yes | Autocomplete — type to search GL accounts. Displays as "GL Name (GL Code)". Selecting a GL also loads sessions linked to that GL. |
| **Recon Date** | Yes | The date this balance applies to. Cannot be a future date. |
| **Source Type** | Yes | SOURCE, DESTINATION, or OTHER. |
| **Assign Balance Name** | Conditional | Appears when Source Type is **OTHER**. A custom label for this balance entry. Required if Source Type is OTHER. |
| **File Tag** | No | Optional tag to link this balance to a specific file. Hidden when Source Type is OTHER. |
| **Session** | No | Optional session within the selected GL. Only shows sessions belonging to the selected GL's module. |
| **Branch** | Conditional | Shown only when the selected module type has **reconType = BRANCH**. |
| **Currency** | Conditional | Shown only when the selected module type has **reconType = BRANCH**. |
| **Opening Balance** | Conditional | Decimal amount. At least one of Opening Balance or Closing Balance must be provided. |
| **Closing Balance** | Conditional | Decimal amount. At least one of Opening Balance or Closing Balance must be provided. |

---

## Approving a Manual Balance {#approve}

On the **Pending** tab, click the **Approve** action on a row.

- Confirm in the dialog.
- The record moves to the **Approved** tab and becomes active.
- The checker's name is recorded in the **Approved By** column.

**Bulk Approve:** On the Pending tab, select multiple rows using the checkboxes, then click **Bulk Approve**. Records that cannot be approved are skipped and reported.

---

## Rejecting a Manual Balance {#reject}

On the **Pending** tab, click the **Reject** action on a row.

- Enter a **rejection reason** in the dialog (required).
- Confirm.
- The record moves to the **Rejected** tab.
- The rejection reason and checker name are recorded.

**Bulk Reject:** On the Pending tab, select multiple rows using the checkboxes, then click **Bulk Reject**. Enter a shared rejection reason that applies to all selected records.

---

## Viewing a Manual Balance's details {#view}

Click the **View** action (eye icon) on any row. The detail page shows:

**Left column:** GL Name, GL Account, Branch.
**Right column:** Opening Balance, Closing Balance, Currency.

**Details section:** Module Type, Source, Recon Date, Session, Requested By, Approved By, Approval Status, Rejection Reason.

An **Edit** button is available on the detail page (subject to permission).

---

## Editing a Manual Balance {#edit}

1. Click the **Edit** action on the list page or the **Edit** button on the detail page.
2. The form opens pre-filled with the current values.
3. Make changes and click **Submit**.

**Note:** Editing any Manual Balance — regardless of its current approval status — resets it back to **PENDING**. The record must be approved again before the reconciliation engine uses it.

---

## Deleting a Manual Balance {#delete}

1. Click the **Delete** action (trash icon) on the list row.
2. Confirm in the dialog.

The record is permanently removed. Deletion is not reversible.

---

## Bulk upload {#bulk-upload}

Use bulk upload to import multiple Manual Balances from an Excel file.

### Download the template

1. On the list page, click **Bulk Upload**.
2. Click **Download Template** to get the Excel template.

**Required columns in the template:**

| Column | Notes |
|---|---|
| Recon Date | Accepts multiple formats: `yyyy-MM-dd`, `dd/MM/yyyy`, `dd-MMM-yyyy`, and others |
| Source Type | Must match a valid SourceType value (SOURCE, DESTINATION, OTHER) |

**Optional columns:**

Custom Source, Opening Balance, Closing Balance, Session, Branch, Currency, File Tag, File Type.

### Upload the file

1. Select the **Module Type** and **GL Account** the file applies to.
2. Choose the filled Excel file.
3. Click **Preview** to validate without saving, or **Upload & Save** to persist the records.
4. A summary is returned showing records saved, skipped (duplicates), and any validation errors.

Rows that already exist in the system (same GL, date, source type, and other identifiers) are skipped automatically.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_MANUAL_BALANCE |
| Add manual balance | CREATE_MANUAL_BALANCE |
| Edit manual balance | EDIT_MANUAL_BALANCE |
| Delete manual balance | DELETE_MANUAL_BALANCE |
| Approve manual balance | APPROVE_MANUAL_BALANCE |
| Reject manual balance | REJECT_MANUAL_BALANCE |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
