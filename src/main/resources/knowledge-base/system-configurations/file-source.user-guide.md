---
module: System Configurations
feature: File Source
doc_type: user_guide
doc_id: file-source-user-guide
version: 1
last_updated: 2026-08-12
---

# File Source — User Guide

> System Configurations > Primary > File Source

## Overview {#overview}

**File Source** (also called Source Locations) tells the reconciliation engine *where* to fetch each expected file. Every File Source record is linked to exactly one **File Configuration**, and it describes the connection details for one of four transport types: **SFTP**, **Database**, **Email**, or **API**.

Before creating a File Source you need:
- An existing **File Configuration** to attach it to.

---

## How to navigate to File Source {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading.
3. Click **Primary** — a submenu expands.
4. Click **File Source** in that submenu.

You land on the File Source list page.

---

## Viewing the list of File Sources {#list}

The list page shows all File Sources in a table with columns:

| Column | What it shows |
|---|---|
| # | Row number |
| Source Type | SFTP, DATABASE, EMAIL, or API |
| Hostname | The server hostname (or email provider for EMAIL type) |
| Port | The connection port |
| File Name | The linked File Configuration name |
| GL Name | The GL account from the linked File Configuration |
| Date Intervals | The date offset in days |
| Status | Active / Inactive badge |

**Searching:** Type in the search box to filter by hostname, source type, GL number, GL name, module type, file type, or file name.

**Pagination:** Use the pagination controls at the bottom.

---

## Adding a new File Source {#add}

1. On the File Source list page, click **Add** (top-right of the table).
2. Select a **Source Type** — the form changes based on your selection.
3. Fill in the fields for that source type (see sections below).
4. Click **Submit** to save.

---

## SFTP source {#sftp}

An SFTP source retrieves files from a remote server over SSH.

| Field | Required | Description |
|---|---|---|
| **File Configuration** | Yes | Search and select the File Configuration this source feeds |
| **Local Path** | Yes | The local directory where files will be downloaded |
| **Remote Path** | Yes | The directory path on the remote SFTP server |
| **Hostname** | Yes | The SFTP server hostname or IP address |
| **Port** | Yes | The SFTP port (typically 22) |
| **Username** | Yes | The SFTP login username |
| **Password** | No | The SFTP password (stored encrypted) |
| **Date Offset (Days)** | No | Days to offset when resolving the file date (default: 0) |

> A **Connection Test** is required before you can submit an SFTP source. The test verifies the server is reachable with the given credentials.

---

## Database source {#database}

A database source queries a remote database and exports the results as a file.

| Field | Required | Description |
|---|---|---|
| **File Configuration** | Yes | The File Configuration this source feeds |
| **Database Type** | Yes | MYSQL, POSTGRESQL, ORACLE, SQLSERVER, or MONGODB |
| **Database Name** | Yes | The database or schema name |
| **Hostname** | Yes | The database server hostname |
| **Port** | Yes | The database port |
| **Username** | Yes | The database login username |
| **Password** | No | The database password (stored encrypted) |
| **Local Path** | Yes | Local directory for exported query results |
| **Remote Path** | Yes | Remote path reference |
| **Auth Database** | No | MongoDB authentication database (default: admin) |
| **Query** | No | The SQL or query string to run against the database |
| **Date Offset (Days)** | No | Days to offset the date filter (default: 0) |

> A **Connection Test** is required before submitting a Database source.

---

## Email source {#email}

An email source fetches file attachments from an email inbox.

| Field | Required | Description |
|---|---|---|
| **File Configuration** | Yes | The File Configuration this source feeds |
| **Email Provider** | Yes | Gmail, Outlook, IMAP, POP3, or Others (custom) |
| **Port** | Yes | Auto-set based on provider (993 for Gmail/Outlook/IMAP, 995 for POP3) |
| **Email Address (Username)** | Yes | The inbox email address to authenticate with |
| **Password** | No | The email account password (stored encrypted) |
| **Local Path** | Yes | Local directory where attachments will be saved |
| **Date Offset (Days)** | No | Days to offset the date filter (default: 0) |

> Each email address can only be registered once per source type. Duplicate email addresses are rejected.

---

## API source {#api}

An API source calls an HTTP endpoint to fetch data.

| Field | Required | Description |
|---|---|---|
| **File Configuration** | Yes | The File Configuration this source feeds |
| **Endpoint URL (Remote Path)** | Yes | The API endpoint URL |
| **Hostname** | Yes | The API server hostname |
| **Port** | Yes | The API port |
| **Protocol** | Yes | HTTP or HTTPS |
| **HTTP Method** | Yes | GET, POST, PUT, DELETE, or PATCH |
| **Local Path** | Yes | Local directory for saved API responses |
| **Auth Type** | Yes | NONE, API_KEY, BEARER, BASIC, JWT_BEARER, or OAUTH_CLIENT |
| **API Key / Bearer Token / Credentials** | Conditional | Depends on Auth Type selected |
| **Body Type** | Yes | JSON, XML, FORM_DATA, RAW, or NONE |
| **Response Data Path** | No | JSONPath expression to extract data from the response |
| **Token Path** | No | JSONPath expression to extract an auth token |
| **Headers** | No | Arbitrary HTTP headers as key-value pairs |
| **API Attributes** | No | Request parameters, body fields, or path variables with type (PARAMS, REQUEST_BODY, PATH_VARIABLE) |
| **Date Offset (Days)** | No | Days to offset the date filter (default: 0) |

---

## Viewing a File Source's details {#view}

From the list page, click the **View** action (eye icon) on any row. The detail page shows all configuration fields for the source type in a two-column layout, plus:

- A **File Configurations** tab listing the linked File Configuration record (file name, file type, source type).

---

## Editing a File Source {#edit}

1. Click the **Edit** action on the list page.
2. The form opens pre-filled with current values.
3. Make changes and click **Update**.

For SFTP and Database sources, the connection test may be required again if the connection details change.

---

## Deleting a File Source {#delete}

1. On the list page, click the **Delete** action (trash icon) on the row.
2. Confirm in the dialog.

The record is deactivated (soft deleted) — it is not visible in the list but is retained in the system for audit purposes.

---

## Downloading / moving files {#download}

From the list page, click the **Download** action (drive icon) on a row. This opens a dialog to trigger a manual file move or download from the source location.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list / search | VIEW_FILE_SOURCE |
| Add file source | CREATE_FILE_SOURCE |
| Edit file source | EDIT_FILE_SOURCE |
| Delete file source | DELETE_FILE_SOURCE |
| Download / move files | DOWNLOAD_FILE_SOURCE |

If a button or action is missing from your screen, your role does not have the required permission. Contact your system administrator.
