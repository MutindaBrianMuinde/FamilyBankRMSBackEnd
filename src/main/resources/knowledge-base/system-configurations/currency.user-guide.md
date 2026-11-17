---
module: System Configurations
feature: Currency
doc_type: user_guide
doc_id: currency-user-guide
version: 1
last_updated: 2026-08-12
---

# Currency — User Guide

> System Configurations > Primary > Currency

## Overview {#overview}

**Currency** records define the monetary units used across ReconMaster. GL accounts, reconciliation contexts, and balance entries reference a currency. Before you can link a GL account to a currency, the currency must exist here.

Each currency has two identifiers:
- **Currency Name** — a three-character label (e.g. *KSH*, *USD*, *EUR*). The field is uppercase-only.
- **Currency Code** — a three-character numeric or alphanumeric code (e.g. *404*, *840*). Also uppercase-only.

Once created, a currency stays active until it is deleted (deactivated). Deletion is soft — the record is hidden from the list but no data is erased.

---

## How to navigate to Currency {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading (grey label).
3. Click **Primary** — a submenu expands.
4. Click **Currency** in that submenu.

You land on the Currencies list page.

---

## Viewing the list of currencies {#list}

The list page shows all active currencies in a table with columns:

| Column | What it shows |
|---|---|
| # | Row number |
| Currency Name | Three-character name label |
| Currency Code | Three-character code |
| Status | Active / Inactive badge |

**Searching:** Type in the search box at the top of the table to filter by currency name. Results update automatically as you type (debounced — updates after you pause typing).

**Pagination:** Use the pagination controls at the bottom to navigate pages.

---

## Adding a new currency {#add}

1. On the Currencies list page, click **Add Currency** (top-right of the table).
2. A dialog opens. Fill in:
   - **Currency Name** *(required)* — enter exactly **3 characters**, uppercase (e.g. `KSH`, `USD`). The field enforces a 3-character limit and converts input to uppercase automatically.
   - **Currency Code** *(required)* — enter exactly **3 characters** (e.g. `404`, `840`). Same uppercase and length enforcement.
3. Click **Submit**.

A success message appears and the list refreshes.

**What can go wrong:**
- If a currency with the same name or code already exists, the submission is rejected — both name and code must be unique across all currencies.
- Both fields are required; Submit stays disabled until both are filled.

---

## Viewing a currency's details {#view}

From the list page, click the **View** action (eye icon) on any row. The detail page shows:

- **Currency Name**, **Currency Code**, **Status**.
- **Created By** and **Created On** date.
- A **GL Accounts** tab listing all GL accounts linked to this currency (showing GL account name, GL number, and status).

Use the **Back** button to return to the list.

---

## Editing a currency {#edit}

**From the list page:**
1. Click the **Edit** action (pencil icon) on the row you want to change.
2. The edit dialog opens pre-filled with current values.
3. Make changes and click **Update**.

**From the detail page:**
1. Open the currency (see Viewing a currency's details above).
2. Click the **Edit** button at the top of the detail page.
3. Make changes and click **Update**.

**Constraints on edit:** The updated name must not already be in use by another currency. If a duplicate name is found, the update is rejected.

---

## Deleting (deactivating) a currency {#delete}

> Deleting a currency hides it from the active list. Historical data linked to the currency is preserved.

1. On the list page, click the **Delete** action (trash icon) on the row.
2. A confirmation dialog appears.
3. Click **Delete** to confirm, or **Cancel** to go back.

After deletion the currency no longer appears in the active list. Its status is set to **Inactive**.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_CURRENCY |
| Add currency | CREATE_CURRENCY |
| Edit currency | EDIT_CURRENCY |
| Delete currency | DELETE_CURRENCY |
| Approve changes | APPROVE_CURRENCY |
| Reject changes | REJECT_CURRENCY |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
