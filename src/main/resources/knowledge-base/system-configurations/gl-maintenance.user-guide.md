---
module: System Configurations
feature: GL Maintenance
doc_type: user_guide
doc_id: gl-maintenance-user-guide
version: 1
last_updated: 2026-08-12
---

# GL Maintenance — User Guide

> System Configurations > Primary > GL Maintenance

## Overview {#overview}

**GL Maintenance** manages the General Ledger accounts used in reconciliation. Each GL account belongs to exactly one Module Type and can be linked to one or more currencies. GL accounts are the unit at which file configurations, matching rules, and reconciliation runs operate.

GL Maintenance uses a **maker-checker** approval workflow: the person who creates or edits a GL account cannot be the same person who approves it. A new or edited GL account sits in **Pending** status until a different authorised user approves it. Only approved GL accounts participate in reconciliation.

---

## How to navigate to GL Maintenance {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading (grey label).
3. Click **Primary** — a submenu expands.
4. Click **GL Maintenance** in that submenu.

You land on the GL Maintenance list page.

---

## Viewing the list of GL accounts {#list}

The list page shows GL accounts grouped by approval status. Three status tabs appear at the top with counts:

- **Approved** — active GL accounts participating in reconciliation.
- **Pending** — accounts awaiting approval.
- **Rejected** — accounts that were rejected.

The columns displayed change per tab:

| Tab | Columns shown |
|---|---|
| Approved | #, GL Account, Currency, Module Type, Requested By, Approved By, Status |
| Pending | #, GL Account, Currency, Module Type, Requested By, Status |
| Rejected | #, GL Account, Currency, Module Type, Requested By, Approved By, Rejection Reason, Status |

**Searching:** Type in the search box to filter by GL name, GL number, statement account number, or module type name.

**Pagination:** Use the pagination controls at the bottom.

---

## Understanding approval status {#approval-status}

Every GL account has an approval status:

| Status | Meaning |
|---|---|
| **Pending** | Created or edited — awaiting approval by a second user |
| **Approved** | Approved by a different user — active and participates in reconciliation |
| **Rejected** | Rejected with a reason — must be edited and resubmitted |

When you create a GL account it immediately enters **Pending**. When you edit an approved GL account, it reverts to **Pending** until re-approved.

The maker and checker must be different users — you cannot approve your own GL account.

---

## Adding a new GL account {#add}

1. On the GL Maintenance list page, click **Add** (top-right of the table).
2. The add form opens. Fill in:

**Required fields:**

| Field | Description |
|---|---|
| **GL Name** | The name of the GL account (max 100 characters) |
| **GL Number** | The GL account number |
| **Module Type** | Search and select the Module Type this GL belongs to |
| **Currency** | Select one or more currencies for this GL |
| **Tolerance** | The reconciliation tolerance amount (must be 0 or greater) |
| **Access Fee** | The access fee amount (must be 0 or greater) |

**Optional fields:**

| Field | Description | Condition |
|---|---|---|
| **Statement Account Number** | The corresponding statement account | Only enabled if the selected Module Type has Third-Party Combined Files, Core Combined Files, or GL Number Match With Statement Account enabled |
| **Allow File Miss** | Reconciliation proceeds even if a file is missing for a date | Always available |
| **Flag Variance as Charge** | Treats variance amounts as charges during posting | Always available |
| **Branches** | Select specific branches to associate with this GL | Only shown if the Module Type's Recon Type is BRANCH |

3. Click **Submit**.

The GL account is saved with **Pending** status and must be approved by a different user before it becomes active.

---

## Approving or rejecting a GL account {#approve-reject}

From the **Pending** tab, users with the APPROVE_GL_MAINTENANCE permission see two actions per row:

**To approve:**
1. Click the **Approve** action on the row.
2. Confirm in the dialog.
3. The GL account moves to **Approved** status and becomes active.

**To reject:**
1. Click the **Reject** action on the row.
2. Enter a rejection reason in the dialog.
3. Click **Reject**.
4. The GL account moves to **Rejected** status. The original submitter can edit it and resubmit.

> The system enforces that the approver and the original submitter are different users. If you submitted the GL account, you will not be able to approve it.

---

## Viewing a GL account's details {#view}

From any tab, click the **View** action (eye icon) on a row. The detail page shows:

- **GL Name**, **GL Number**, **Module Type**, **Currency** (all linked currencies).
- Three tabs:
  - **Files** — file configurations attached to this GL (file name, extension, type, source type, date format, status).
  - **Recon** — reconciliation runs for this GL (date, status, processing time, module name).
  - **Rollbacks** — rollback history for this GL (recon date, rollback date, requested by, reason, request status).

From the detail page you can also **Export** the GL configuration as a JSON file or **Edit** the GL account.

---

## Editing a GL account {#edit}

1. Click the **Edit** action on the list page, or the **Edit** button on the detail page.
2. The edit form opens pre-filled with current values.
3. Make changes and click **Update**.

Editing an approved GL account resets it to **Pending** status. It must be re-approved before it participates in reconciliation again.

---

## Bulk importing GL accounts {#bulk-import}

To create multiple GL accounts at once using an Excel file:

1. Click **Download Template** to get the Excel template with the required columns and sample data.
2. Fill in the template with your GL account data.
3. Click **Import** and upload the completed file.
4. The system processes the file and reports how many accounts were created and how many failed validation.

Bulk-imported GL accounts also enter **Pending** status and require approval.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_GL_MAINTENANCE |
| Add GL account | CREATE_GL_MAINTENANCE |
| Edit GL account | EDIT_GL_MAINTENANCE |
| Approve GL account | APPROVE_GL_MAINTENANCE |
| Reject GL account | REJECT_GL_MAINTENANCE |
| Export GL configuration | EXPORT_GL_MAINTENANCE |
| Delete GL account | DELETE_GL_MAINTENANCE |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
