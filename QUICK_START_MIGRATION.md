# Quick Start - Line Filter Migration

## IMPORTANT: Run Migration BEFORE Starting the App

### Option 1: Automatic Migration (Recommended)
```bash
./migrate-line-filters.sh
```
This script will:
- Create the new `gfr_line_filter_rules` table
- Migrate your existing configurations automatically
- Prompt you for MySQL password

### Option 2: Manual Migration
```bash
mysql -u root -p fam_recon_db < src/main/resources/db-migration-line-filters.sql
```

### Option 3: Using MySQL Client
```sql
mysql -u root -p
USE fam_recon_db;
SOURCE /home/jamesmn/apps/emtech/backend/fam-recon-master-backend/src/main/resources/db-migration-line-filters.sql;
```

## After Migration

Start the application:
```bash
./gradlew bootRun
```

## Verify Migration Success

Check the new table was created:
```sql
USE fam_recon_db;
SHOW TABLES LIKE 'gfr_line_filter_rules';
SELECT COUNT(*) FROM gfr_line_filter_rules;
```

## Test with New Format

Example API request to `/api/v1/gfr/preview`:
```json
{
  "glMaintenanceId": 12345,
  "fileConfigId": 1,
  "lineFilter": {
    "lineFilters": [
      {
        "type": "skip_header",
        "value": "1",
        "enabled": true,
        "priority": 1
      },
      {
        "type": "contains",
        "value": "TXN",
        "enabled": true,
        "priority": 2
      }
    ]
  }
}
```

## What If Something Goes Wrong?

If the app doesn't start or you see errors:

1. **Check migration ran successfully:**
   ```bash
   mysql -u root -p -e "USE fam_recon_db; DESCRIBE gfr_line_filter_rules;"
   ```

2. **Check application logs:**
   ```bash
   tail -f src/main/resources/logs/exceptions/*.log
   ```

3. **Rollback if needed:**
   ```sql
   DROP TABLE gfr_line_filter_rules;
   ```
   Then restore the previous code version.

## Key Changes Summary

✅ **New Table:** `gfr_line_filter_rules` for storing multiple filter rules
✅ **Enhanced Filtering:** 14 filter types with priority-based execution
✅ **Regex Support:** Full regex with flags (i, m, s, u, d)
✅ **Backward Compatible:** Old configurations auto-migrated
✅ **No Data Loss:** All existing configs preserved and converted

For full documentation, see: LINE_FILTER_MIGRATION.md
