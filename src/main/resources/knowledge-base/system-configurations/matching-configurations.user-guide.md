---
module: System Configurations
feature: Matching Configurations
doc_type: user_guide
doc_id: matching-configurations-user-guide
version: 1
last_updated: 2026-08-12
---

# Matching Configurations — User Guide

> System Configurations > Primary > Matching Configurations

## Overview {#overview}

**Matching Configurations** define how the reconciliation engine compares records from two sides of a transaction. Each Matching Configuration belongs to exactly one **Module Type** and holds four types of child configuration:

| Child type | Purpose |
|---|---|
| **Pair Identifiers** | Columns used to pair (link) a source record to a destination record |
| **Matching Rules** | Column-level rules with optional pre-conditions that determine whether two paired records are considered matched |
| **Duplicate Key Identifiers** | Columns used to detect duplicate records within a file |
| **Charge Identifiers** | Rules that identify charge/fee transactions within a reconciliation |

A module type can have only one Matching Configuration. Before creating one, the Module Type must already exist.

---

## How to navigate to Matching Configurations {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading.
3. Click **Primary** — a submenu expands.
4. Click **Matching Configurations** in that submenu.

You land on the Matching Configurations list page.

---

## Viewing the list {#list}

| Column | What it shows |
|---|---|
| # | Row number |
| Module Type | The module this configuration belongs to |
| Pair Identifiers | Count of pair identifier records |
| Rules | Count of matching rules |
| Status | Active / Inactive badge |

**Searching:** Filter by matching configuration name or module type name.

**Pagination:** Controls at the bottom of the table.

---

## Adding a Matching Configuration {#add}

Click **Add Matching Config**. The form uses a **5-step wizard**.

### Step 1 — Basic info

| Field | Required | Description |
|---|---|---|
| **Configuration Name** | Yes | Auto-filled as "{Module Name} Rule"; editable (max 100 characters) |
| **Module Type** | Yes | Select the module this configuration belongs to. Each module can have only one Matching Configuration. |

### Step 2 — Pair Identifiers

Pair Identifiers tell the engine which columns to use to link a source row to a destination row.

For each pair identifier:

| Field | Required | Description |
|---|---|---|
| **Source Column** | Yes | Column from the source file |
| **Destination Column** | Yes | Column from the destination file |
| **Operator** | Yes | How the two column values are compared (see Operators below). On many-to-many modules, limited to Equals, Contains, Matches Regex. |
| **Value** | No | A literal value to compare against (some operators require this) |
| **Group** | No | Groups pair identifiers that should be evaluated together |

Use **Add Row** to add more pairs. Use the delete icon on a row to remove it.

### Step 3 — Matching Rules

Matching Rules determine whether paired records are reconciled. Each rule can optionally have **Match Conditions** — pre-filters that must pass before the rule is applied.

For each rule:

| Field | Required | Description |
|---|---|---|
| **Rule Name** | Yes | A descriptive name for this rule |
| **Source Column** | Yes | Column from the source file |
| **Destination Column** | Yes | Column from the destination file |
| **Operator** | Yes | Comparison operator (Equals, Not Equals, Contains, Not Contains, Empty, Not Empty, Matches Regex, Not Matches Regex) |
| **Value** | No | Literal comparison value |
| **Group** | No | Groups rules evaluated together |
| **Tolerance** | No | Numeric tolerance for amount comparisons (0 or greater) |
| **Priority** | No | Execution order — lower number runs first |

**Match Conditions (nested per rule):**

Conditions act as pre-filters: the rule only applies when all conditions pass.

| Field | Required | Description |
|---|---|---|
| **Applies To** | Yes | SOURCE or DESTINATION — which side the condition inspects |
| **Apply to Specific Column** | No | Toggle on to restrict the condition to a named column |
| **Column Name** | Conditional | Required when Apply to Specific Column is on |
| **Operator** | Yes | STARTS_WITH, ENDS_WITH, CONTAINS, EQUALS, MATCHES_REGEX, IS_EMPTY, LENGTH_GREATER_THAN, LENGTH_LESS_THAN, LENGTH_EQUALS |
| **Condition Value** | Conditional | Required for all operators except IS_EMPTY |
| **Logical Operator** | Conditional | AND or OR — required for every condition after the first |

Conditions are evaluated in the order they are added (sequence order). The first condition must not have a logical operator. Every subsequent condition must have one.

### Step 4 — Duplicate Keys

Duplicate Key Identifiers tell the engine which column combinations identify duplicate records within a file.

Select one or more **Source Columns** and one or more **Destination Columns** from the available column list. Use **Select All** to pick all columns at once.

### Step 5 — Charge Identifiers

Charge Identifiers flag specific transactions as charges or fees.

For each charge identifier:

| Field | Required | Description |
|---|---|---|
| **GL Account** | Yes | The approved, active GL account this charge applies to |
| **Apply On** | Yes | SOURCE or DESTINATION — which file side to inspect |
| **Identification Type** | Yes | COLUMN_MATCH (match a column value) or GROUP_AMOUNT (group by amount) |
| **Conditions** | Yes | Column, operator, and value for COLUMN_MATCH; column for GROUP_AMOUNT |

After completing all steps, click **Submit**.

> The form auto-saves a draft to your browser's local storage as you fill it in. If you navigate away and return, the draft is restored. Clear the draft manually if you want to start fresh.

---

## Viewing a Matching Configuration's details {#view}

From the list page, click the **View** action (eye icon). The detail page shows:

- **Module Type**, **Status**, **Created By**, **Created On** at the top.
- Four tabs:
  - **Pair Identifiers** — Source Column, Destination Column, Operator, Value, Status.
  - **Matching Rules** — Rule Name, Source Column, Destination Column, Operator, Tolerance, Priority, Status.
  - **Duplicate Keys** — Source Columns and Destination Columns selected.
  - **Charges** — GL Account, Source Type, Identification Type, Column, Operator, Value.

---

## Editing a Matching Configuration {#edit}

1. Click the **Edit** action on the list page, or the **Edit** button on the detail page.
2. The 5-step wizard re-opens pre-filled with current values.
3. Modify any step and click **Submit**.

All child items (rules, pairs, duplicate keys, charges) can be added, updated, or removed during edit.

---

## Deleting a Matching Configuration {#delete}

1. Click the **Delete** action (trash icon) on the list row.
2. Confirm in the dialog.

The configuration is deactivated (soft deleted) and no longer visible in the list.

---

## Operators reference {#operators}

**Rule and Pair Identifier operators:**

| Operator | Description |
|---|---|
| Equals | Column values must be equal |
| Not Equals | Column values must differ |
| Contains | Source value contains destination value (or vice versa) |
| Not Contains | Source value does not contain destination value |
| Empty | Column must be empty / null |
| Not Empty | Column must have a value |
| Matches Regex | Value matches a regular expression pattern |
| Not Matches Regex | Value does not match a regular expression pattern |

**Match Condition operators:**

| Operator | Description |
|---|---|
| Starts With | Value starts with the condition value |
| Ends With | Value ends with the condition value |
| Contains | Value contains the condition value |
| Equals | Value exactly matches the condition value |
| Matches Regex | Value matches the regex pattern |
| Is Empty | Value is empty or null (no condition value needed) |
| Length Greater Than | String length exceeds the condition value (integer) |
| Length Less Than | String length is below the condition value (integer) |
| Length Equals | String length equals the condition value (integer) |

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_MATCHING_CONFIGURATION |
| Add matching configuration | CREATE_MATCHING_CONFIGURATION |
| Edit matching configuration | EDIT_MATCHING_CONFIGURATION |
| Delete matching configuration | DELETE_MATCHING_CONFIGURATION |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
