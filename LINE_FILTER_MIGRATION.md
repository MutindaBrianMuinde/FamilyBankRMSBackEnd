# Line Filter System Migration Guide

## Overview
The line filter system has been upgraded from a single-filter legacy system to a powerful multi-filter system with priority-based execution.

## Migration Steps

### Step 1: Database Migration (IMPORTANT - Do this FIRST)

Before starting the application with the new code, run the migration script to:
1. Create the new `gfr_line_filter_rules` table
2. Migrate existing legacy filter configurations to the new system
3. Preserve your existing data

**Execute the migration:**
```bash
mysql -u root -p fam_recon_db < src/main/resources/db-migration-line-filters.sql
```

Or connect to MySQL and run the script:
```sql
USE fam_recon_db;
SOURCE /path/to/src/main/resources/db-migration-line-filters.sql;
```

### Step 2: Start the Application

After running the migration, start the application normally:
```bash
./gradlew bootRun
```

Hibernate will automatically create any missing columns in the `gfr_line_filter_rules` table if needed.

## What Changed?

### Old Request Format (DEPRECATED)
```json
{
  "lineFilter": {
    "id": null,
    "lineIdentifierType": "starts_with",
    "lineIdentifierValue": "TXN",
    "skipHeaderLines": 1,
    "skipFooterLines": 2
  }
}
```

### New Request Format (REQUIRED)
```json
{
  "lineFilter": {
    "id": null,
    "lineFilters": [
      {
        "id": 1,
        "type": "skip_header",
        "value": "1",
        "enabled": true,
        "priority": 1,
        "regexFlags": "",
        "captureGroup": 0
      },
      {
        "id": 2,
        "type": "starts_with",
        "value": "TXN",
        "enabled": true,
        "priority": 2,
        "regexFlags": "",
        "captureGroup": 0
      },
      {
        "id": 3,
        "type": "skip_footer",
        "value": "2",
        "enabled": true,
        "priority": 99,
        "regexFlags": "",
        "captureGroup": 0
      }
    ]
  }
}
```

## New Filter Types (14 Available)

1. **skip_header** - Skip N lines from top (priority: 1)
2. **skip_footer** - Skip N lines from bottom (priority: 99)
3. **starts_with** - Line starts with value
4. **ends_with** - Line ends with value
5. **contains** - Line contains value
6. **not_contains** - Line doesn't contain value
7. **equals** - Exact match
8. **not_equals** - Not exact match
9. **matches** - Regex match with flags & capture groups
10. **not_matches** - Inverse regex match
11. **is_empty** - Empty or whitespace only
12. **not_empty** - Has content
13. **length_greater** - Length > N characters
14. **length_less** - Length < N characters

## Regex Flags (for `matches` and `not_matches` types)

- **i** - Case insensitive
- **m** - Multiline mode
- **s** - Dotall mode (. matches newlines)
- **u** - Unicode-aware case folding
- **d** - Unix lines mode

Example with regex:
```json
{
  "type": "matches",
  "value": "^Transaction.*(?<date>\\d{4}-\\d{2}-\\d{2})",
  "enabled": true,
  "priority": 2,
  "regexFlags": "i",
  "captureGroup": 1
}
```

## Priority-Based Execution

Filters are executed in order of priority (lowest to highest):
- Priority 1: Header skipping (runs first)
- Priority 2-98: Content filters
- Priority 99: Footer skipping (runs last)

## API Endpoints (Unchanged)

All existing endpoints work the same way:
- `POST /api/v1/gfr/add` - Create config
- `PUT /api/v1/gfr/update` - Update config
- `GET /api/v1/gfr/{id}` - Get config
- `POST /api/v1/gfr/preview` - Preview with filters

## Troubleshooting

### Issue: Application won't start
**Solution:** Make sure you ran the migration script FIRST

### Issue: Foreign key constraint error
**Solution:** Check that `gfr_line_filters` table exists and has data

### Issue: Old configurations not working
**Solution:** The migration script automatically converts old configs. Check the `gfr_line_filter_rules` table to see the converted rules.

### Issue: Need to rollback
**Solution:** 
1. Stop the application
2. Drop the new table: `DROP TABLE gfr_line_filter_rules;`
3. Restore old code version
4. Restart

## Database Schema

### gfr_line_filters (Main table)
- `id` (BIGINT, PK) - Shared with filetype_config
- Legacy columns remain but are unused

### gfr_line_filter_rules (New table)
- `id` (BIGINT, PK, Auto-increment)
- `line_filter_id` (BIGINT, FK → gfr_line_filters.id)
- `type` (VARCHAR(50)) - Filter type
- `value` (VARCHAR(500)) - Filter value
- `enabled` (BOOLEAN) - Enable/disable
- `priority` (INT) - Execution order
- `regex_flags` (VARCHAR(20)) - Regex flags
- `capture_group` (INT) - Capture group for regex

## Support

For issues or questions, contact the development team.
