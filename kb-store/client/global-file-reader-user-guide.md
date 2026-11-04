---
module: System Configurations
feature: Global File Reader
doc_type: user_guide
doc_id: global-file-reader-user-guide
version: 1
last_updated: 2026-08-12
---

# Global File Reader — User Guide

> System Configurations > Primary > Global File Reader

## Overview {#overview}

**Global File Reader (GFR)** is the parsing engine configuration for ReconMaster. It tells the system exactly how to read each financial file — which delimiter to use, where columns are, how to identify debits vs credits, how to extract a reference number, and how to find opening and closing balances.

Every GFR configuration is tied to a specific **GL Maintenance** record and a **File Configuration**. The combination is unique: one GL + one file config can have only one GFR configuration.

A GFR configuration contains:

| Component | Purpose |
|---|---|
| **Basic Config** | File format settings (delimiter, parsing method, column count, amount format) |
| **Line Filters** | Rules that include or exclude rows from parsing |
| **Column Mappings** | Maps file columns to transaction fields |
| **Transaction Type Filter** | Identifies which transactions are debits and which are credits |
| **Reference Pipeline** | Extracts the reference/transaction number from a column or combination of columns |
| **Balance Extraction** | Locates the opening and closing balance in the file |

There is no approval workflow for GFR configurations — changes take effect immediately on save.

---

## How to navigate to Global File Reader {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading.
3. Click **Primary** — a submenu expands.
4. Click **Global File Reader** in that submenu.

You land on the Global File Reader list page.

---

## Viewing the list {#list}

| Column | What it shows |
|---|---|
| # | Row number |
| GL Maintenance | The GL account name and number |
| File Config | File name, extension, type, and source type |
| Mgt Type | Management type (Reconciliation, Settlement, Posting) |
| Total Columns | Number of expected columns in the file |
| Amount Format | The numeric format pattern for amounts |

**Row actions:** View, Edit, Delete.

**Pagination:** Page size up to 1 000 records.

---

## Adding a GFR configuration {#add}

Click **Add** (top-right of the table). The form opens as a **multi-step wizard**.

---

### Step 1 — Basic Config {#step-basic}

| Field | Required | Description |
|---|---|---|
| **Module Type** | Yes | The module this configuration belongs to |
| **GL Maintenance** | Yes | The GL account. Autocomplete search. |
| **File Configuration** | Yes | The file config record linked to this GL |
| **Management Type** | Yes | Reconciliation, Settlement, or Posting |
| **Parsing Method** | Yes | How the file is structured — Delimited, Fixed Width, or XML |
| **Delimiter** | Conditional | Required for Delimited files. Common options: comma, pipe, tab, semicolon. Select "Other" to enter a custom delimiter. |
| **Custom Delimiter** | Conditional | Required when Delimiter is "Other" |
| **Skip Lines** | No | Number of header lines to skip before data begins |
| **Sheet Index** | No | For Excel files — which sheet (0-based) contains the data |
| **Total Columns** | No | Expected number of columns per row |
| **Amount Format** | No | A number format pattern (e.g., `###,##0.00`) used to parse amount values |
| **XML Record Path** | Conditional | Required for XML files — the dot-separated path to the repeating record element (e.g., `Document.BkToCstmrStmt.Stmt.Ntry`) |
| **XML Namespace** | Conditional | The namespace URI, if the XML file uses namespaces |

---

### Step 2 — Line Identification (Line Filters) {#step-filters}

Line filters control which rows in the file are processed. Rules can include or exclude rows based on their content.

For each filter rule:

| Field | Required | Description |
|---|---|---|
| **Type** | Yes | The matching method: `starts_with`, `ends_with`, `contains`, `not_contains`, `equals`, `not_equals`, `matches` (regex), `not_matches`, `is_empty`, `not_empty`, `length_greater`, `length_less`, `skip_header`, `skip_footer` |
| **Apply To** | No | `entire_line` (default) or `column` |
| **Column Index** | Conditional | 0-based column position when Apply To is "column" |
| **Value** | Conditional | The pattern or literal value to match against |
| **Action** | Yes | INCLUDE or EXCLUDE rows that match this rule |
| **Priority** | No | Order of evaluation (lower = first) |
| **Case Sensitive** | No | Whether text matching is case-sensitive (default: true) |
| **Logic Operator** | No | AND or OR — how this filter combines with others in the same group |

---

### Step 3 — Column Configuration {#step-columns}

Maps each column in the file to a transaction field.

For each column:

| Field | Required | Description |
|---|---|---|
| **Column Name** | Yes | The system field name this column maps to (e.g., `amount`, `date`, `reference`) |
| **Column Index** | Yes | 0-based position in the file |
| **Header** | No | Display header |
| **Type** | No | Data type: text, number, date, etc. |
| **Format** | No | Date or number format pattern |
| **Mandatory** | No | Whether this column must have a value for the row to be valid |
| **Start / End Position** | Conditional | Required for Fixed Width files — character positions |
| **XML Path** | Conditional | XPath expression for XML files |
| **Advanced Type** | No | REGEX, BRIDGE, or COMPARISON — for complex extraction |
| **Regex Pattern / Group** | Conditional | Required when Advanced Type is REGEX |
| **Bridge Column Name** | Conditional | Required when Advanced Type is BRIDGE |

---

### Step 4 — Reference Pipeline {#step-reference}

The Reference Pipeline extracts the transaction reference number (e.g., an RRN, cheque number, or transaction ID) from the parsed row.

The pipeline contains one or more **Reference Rules** evaluated in priority order. Each rule tries to extract a reference; the first successful rule wins.

For each rule:

| Field | Required | Description |
|---|---|---|
| **Rule Name** | Yes | Descriptive name |
| **Rule Type** | Yes | DIRECT (use column as-is), REGEX (extract via pattern), SUBSTRING, COMBINE (join multiple columns), DB_LOOKUP, or CROSS_REFERENCE |
| **Priority Order** | Yes | Evaluation sequence (lower = earlier) |
| **Column Index** | Conditional | Source column (for DIRECT, REGEX, SUBSTRING) |
| **Regex / Flags / Capture Group** | Conditional | Required for REGEX type |
| **Substring Start / Length** | Conditional | Required for SUBSTRING type |
| **Columns to Combine** | Conditional | List of column indexes for COMBINE type |
| **Value Separator** | No | Separator between combined values |
| **Prefix / Suffix** | No | Text to prepend or append to the extracted value |
| **Fallback Value** | No | Used if this rule fails to extract a value |
| **Conditions** | No | Filters that must pass before this rule is applied |

**Global Fallback:** A default reference value used if no rule succeeds.

---

### Step 5 — Balance Extraction {#step-balance}

Tells the engine where to find the opening and closing balance in the file.

| Field | Required | Description |
|---|---|---|
| **Enabled** | Yes | Toggle on to enable balance extraction |
| **Extraction Method** | Yes | How to find the balance: ROW_IDENTIFIER, RUNNING_BALANCE, REGEX_EXTRACTION, XML_EXTRACTION, STATIC_VALUE, CALCULATION, CALCULATE_FROM_TRANSACTIONS, DATABASE_QUERY_BALANCE |
| **Balance Column Index** | Conditional | Which column holds the balance value |
| **Search Direction** | No | TOP_DOWN or BOTTOM_UP — which end of the file to start from |
| **Regex Pattern** | Conditional | Pattern to locate the balance row |
| **Multi-Balance Mode** | No | Toggle on if the file contains a table of balances for multiple accounts |

Configure separate rules for **Opening Balance** and **Closing Balance**.

---

## Previewing a GFR configuration {#preview}

Before saving, use the **Preview** button on any step to test the configuration against a real file:

- **Transaction Preview** — shows parsed rows with all mapped columns.
- **Reference Pipeline Preview** — shows the extracted reference for each row.
- **Balance Preview** — shows the extracted opening and closing balances.

The preview generates a `previewId` that is reused for subsequent previews in the same session, avoiding re-reading the file each time.

---

## Viewing a GFR configuration's details {#view}

Click the **View** action on a list row. The detail page shows:

**Header:** GL Account, File Configuration, Management Type, Parsing Method, Created By, Created On.

**Tabs:**
- **Line Filters** — all filter rules with type, apply-to, value, priority, action, case-sensitive flag.
- **Columns Mapped** — all column mappings with name, header, type, format.
- **Reference Pipeline** — all reference rules with name, type, regex, priority.
- **Balance Extraction** — opening and closing balance rules with extraction method, column index, search direction, regex.

---

## Editing a GFR configuration {#edit}

Click the **Edit** action on the list row. The multi-step wizard re-opens pre-filled with current values. All sections — basic config, line filters, columns, reference pipeline, and balance extraction — can be modified. Click **Submit** to save.

Changes take effect immediately without approval.

---

## Deleting a GFR configuration {#delete}

Click the **Delete** action on the list row and confirm. The configuration and all its child records (columns, filters, transaction type filter, reference pipeline, balance config) are permanently removed. Deletion is not reversible.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list | VIEW_GLOBAL_FILE_READER |
| View details | VIEW_GLOBAL_FILE_READER |
| Add configuration | CREATE_GLOBAL_FILE_READER |
| Edit configuration | EDIT_GLOBAL_FILE_READER |
| Delete configuration | DELETE_GLOBAL_FILE_READER |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
