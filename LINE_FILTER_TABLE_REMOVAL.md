# GFR Line Filter Table Removal - Migration Guide

## Overview
Removed the unnecessary `gfr_line_filters` intermediary table and established a direct `@OneToMany` relationship between `GFRFiletypeConfig` and `LineFilterRule`.

## Changes Made

### 1. Entity Changes

**GFRFiletypeConfig.java**
- Removed: `@OneToOne GFRLineFilter lineFilter`
- Added: `@OneToMany List<LineFilterRule> lineFilters`

**LineFilterRule.java**
- Changed `@ManyToOne` relationship from `GFRLineFilter lineFilter` to `GFRFiletypeConfig filetypeConfig`
- Updated foreign key column from `line_filter_id` to `filetype_config_id`

**Deleted Files:**
- `GFRLineFilter.java` - Entity class (no longer needed)
- `GFRLineFilterRepo.java` - Repository interface (no longer needed)
- `GFRLineFilterRequest.java` - Already deleted in previous refactoring

### 2. Service Layer Changes

**ConfigurationLoader.java**
- Removed `GFRLineFilterRepo` dependency
- Removed separate query for `GFRLineFilter`
- Updated `mapToProductsConfig()` to use `fileType.getLineFilters()` directly
- Signature changed from: `mapToProductsConfig(..., GFRLineFilter lineFilter, ...)`
- To: `mapToProductsConfig(..., GFRTrantypeFilter trantypeFilter)`

**GFRService.java**
- Updated `addGFRConfiguration()` to set rules on `filetypeConfig.setLineFilters()` instead of creating `GFRLineFilter`
- Updated `updateLinesFilterConfig()` to work directly with `existingFiletype.getLineFilters()`
- Changed rule builder from `.lineFilter(lineFilter)` to `.filetypeConfig(filetypeConfig)`
- Removed `existingFiletype.setLineFilter(lineFilter)` call

### 3. Database Migration

**Migration File:** `db-migration-remove-gfr-line-filters.sql`

Steps performed:
1. Drop foreign key constraint on `gfr_line_filter_rules.line_filter_id`
2. Drop `line_filter_id` column
3. Add new `filetype_config_id` column
4. Migrate data (line_filter_id → filetype_config_id, they're identical due to @MapsId)
5. Add new foreign key constraint to `gfr_filetypes_config`
6. Drop `gfr_line_filters` table

**Migration Script:** `migrate-remove-line-filters-table.sh`

## Running the Migration

### Prerequisites
- Backup your database first!
- Stop the application

### Execute Migration

```bash
# Option 1: Using the script
./migrate-remove-line-filters-table.sh

# Option 2: Manual execution
mysql -u root -p fam_recon_db < src/main/resources/db-migration-remove-gfr-line-filters.sql
```

### Verification

After migration, verify:
```sql
-- Check table structure
DESCRIBE gfr_line_filter_rules;

-- Verify all rules have filetype_config_id
SELECT COUNT(*) FROM gfr_line_filter_rules WHERE filetype_config_id IS NULL;
-- Should return 0

-- Confirm gfr_line_filters is gone
SHOW TABLES LIKE 'gfr_line_filters';
-- Should return empty set

-- Check foreign key exists
SHOW CREATE TABLE gfr_line_filter_rules;
-- Should show fk_line_filter_rules_filetype_config constraint
```

## Benefits

1. **Simpler Data Model** - Removed unnecessary intermediary table
2. **Better Performance** - One less join when querying line filter rules
3. **Cleaner Code** - Direct relationship is more intuitive
4. **Reduced Complexity** - No need for @MapsId one-to-one relationship

## API Compatibility

✅ **No API changes required** - The request/response structure remains the same:

```json
{
    "lineFilters": [
        {
            "id": 1,
            "type": "skip_header",
            "value": "1",
            "enabled": true,
            "priority": 1,
            "regexFlags": "",
            "captureGroup": 0
        }
    ]
}
```

## Rollback (if needed)

To rollback this migration:
1. Create `gfr_line_filters` table
2. Populate it with unique IDs from `gfr_filetypes_config`
3. Add `line_filter_id` column to `gfr_line_filter_rules`
4. Copy `filetype_config_id` to `line_filter_id`
5. Restore the entities and code

**Note:** It's recommended to test thoroughly before considering rollback unnecessary.
