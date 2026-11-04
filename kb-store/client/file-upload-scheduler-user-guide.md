---
module: System Configurations
feature: File Upload Scheduler
doc_type: user_guide
doc_id: file-upload-scheduler-user-guide
version: 1
last_updated: 2026-08-12
---

# File Upload Scheduler — User Guide

> System Configurations > GL Configs > File Upload Scheduler

## Overview {#overview}

The **File Upload Scheduler** controls when and how often ReconMaster automatically pulls a financial file from its source location. Each scheduler record links a **Source Location** (an SFTP server, API endpoint, local directory, database connection, or email inbox) to a schedule — a time-of-day and frequency — and the system generates a cron expression from that schedule to drive automated file retrieval.

There is no approval workflow. Schedulers activate immediately on creation and changes take effect immediately on save.

Before creating a scheduler you need:
- An existing **Source Location** configured under Source Location Configurations.

---

## How to navigate to File Upload Scheduler {#navigation}

1. Log in to ReconMaster.
2. In the left sidebar, locate the **system configurations** section heading.
3. Click **GL Configs** — a submenu expands.
4. Click **File Upload Scheduler** in that submenu.

You land on the File Upload Scheduler list page.

Sidebar route: `/admin/configurations/file-scheduler`

---

## Viewing the list {#list}

| Column | What it shows |
|---|---|
| # | Row number |
| Source Type | The schedule type (API, SFTP, LOCAL, DATABASE, EMAIL) |
| File Name | The file name from the linked Source Location's file configuration |
| GL Account | The GL account name from the linked file configuration |
| Input Time | The time-of-day the scheduler fires (HH:mm) |
| Frequency | How often the scheduler fires (Daily, Weekly, Monthly, Hourly, Custom) |
| Status | Active (enabled) or Inactive (disabled) badge |

**Row actions:**

| Action | Visible when | What it does |
|---|---|---|
| View | Always | Opens the scheduler detail page |
| Edit | Status is Active | Opens the edit form |
| Deactivate | Status is Active | Prompts confirmation, then disables the scheduler |
| Activate | Status is Inactive | Prompts confirmation, then re-enables the scheduler |

There is no bulk action on this list.

---

## Adding a scheduler {#add}

1. Click **Add** (top-right of the list).
2. Fill in the scheduler form.
3. Click **Submit**.

The scheduler is created in Active status and begins running immediately at the configured schedule.

### Form fields

| Field | Required | Description |
|---|---|---|
| **Schedule Type** | Yes | The source protocol: EMAIL, SFTP, API, LOCAL, or DATABASE. Must match the type of the selected Source Location. |
| **Source Location** | Yes | The source location to pull files from. Searchable dropdown populated from configured Source Locations. |
| **Input Time** | Yes | Time-of-day in HH:mm format (e.g., `08:00`). The cron expression is generated from this value. |
| **Frequency** | Yes | How often the schedule fires. Options: DAILY, WEEKLY, MONTHLY, HOURLY, CUSTOM. Default: DAILY. |
| **Custom Regex** | Conditional | A raw cron expression. Required and used as-is when Frequency is CUSTOM. |

> **Schedule Type must match Source Location type.** If you select Schedule Type = SFTP but the chosen Source Location is of type LOCAL, the system will reject the request.

---

## Viewing a scheduler's details {#view}

Click **View** on a list row. The detail page shows:

**Header fields (two columns):**

| Left | Right |
|---|---|
| Schedule Type | Input Time |
| Frequency | Status |

**Tabs:**

| Tab | What it shows |
|---|---|
| **Source Location** | The linked Source Location with Source ID, Source Type, File Name, Status. Click **View** on the row to navigate to that Source Location's detail page. |

---

## Editing a scheduler {#edit}

Click **Edit** on a list row. The form opens pre-filled with current values. All fields can be modified.

- Changing the Schedule Type requires that the new type still matches the selected Source Location.
- Changing the Frequency or Input Time regenerates the cron expression automatically.
- Click **Submit** to save. Changes take effect immediately.

If you navigate away with unsaved changes, a confirmation dialog warns you before leaving.

---

## Deactivating a scheduler {#deactivate}

On a row with Status = Active, click **Deactivate** and confirm. The scheduler's enabled flag is set to false. It no longer fires until re-activated.

---

## Activating a scheduler {#activate}

On a row with Status = Inactive, click **Activate** and confirm. The scheduler's enabled flag is set to true and it resumes firing at the configured schedule.

---

## Deleting a scheduler {#delete}

There is no Delete button on the list — schedulers are deactivated rather than deleted from the UI. A hard-delete API endpoint exists at `DELETE /api/v1/scheduler-configs/{id}` but is not exposed in the current UI.

---

## Permissions {#permissions}

| Action | Required permission |
|---|---|
| View list | VIEW_FILE_CONFIGURATION |
| View details | VIEW_FILE_CONFIGURATION |
| Add / Edit scheduler | EDIT_FILE_CONFIGURATION |
| Deactivate / Activate | DELETE_FILE_CONFIGURATION |

> Scheduler permissions currently reuse the File Configuration permission set. If a button is missing from your screen, your role does not have the required permission. Contact your system administrator.
