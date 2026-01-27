-- Migration to remove gfr_line_filters table and update foreign key in gfr_line_filter_rules
-- Date: 2026-01-16

USE fam_recon_db;

-- Step 1: Drop the foreign key constraint on gfr_line_filter_rules
ALTER TABLE gfr_line_filter_rules 
DROP FOREIGN KEY IF EXISTS fk_line_filter_rules_line_filter;

-- Step 2: Drop the old line_filter_id column
ALTER TABLE gfr_line_filter_rules 
DROP COLUMN IF EXISTS line_filter_id;

-- Step 3: Add new filetype_config_id column
ALTER TABLE gfr_line_filter_rules 
ADD COLUMN filetype_config_id BIGINT AFTER capture_group;

-- Step 4: Migrate data - the gfr_line_filters.id was same as filetype_config.id due to @MapsId
-- So line_filter_id is already the filetype_config_id
UPDATE gfr_line_filter_rules 
SET filetype_config_id = line_filter_id
WHERE filetype_config_id IS NULL;

-- Step 5: Add foreign key constraint to filetype_config_id
ALTER TABLE gfr_line_filter_rules 
ADD CONSTRAINT fk_line_filter_rules_filetype_config 
FOREIGN KEY (filetype_config_id) REFERENCES gfr_filetypes_config(id) ON DELETE CASCADE;

-- Step 6: Drop the gfr_line_filters table (no longer needed)
DROP TABLE IF EXISTS gfr_line_filters;

-- Verify migration
SELECT 'Migration complete. Remaining line filter rules:' AS status;
SELECT COUNT(*) AS total_rules FROM gfr_line_filter_rules;
SELECT 'Rules by filetype:' AS breakdown;
SELECT filetype_config_id, COUNT(*) AS rule_count 
FROM gfr_line_filter_rules 
GROUP BY filetype_config_id;
