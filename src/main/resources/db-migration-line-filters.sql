-- Migration script for Line Filters update
-- This script handles the transition from legacy single filter to multi-filter system
-- Execute this BEFORE running the application with the new code

-- Step 1: Create the new line filter rules table
CREATE TABLE IF NOT EXISTS gfr_line_filter_rules (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    type VARCHAR(50) NOT NULL,
    value VARCHAR(500),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    priority INT NOT NULL DEFAULT 0,
    regex_flags VARCHAR(20),
    capture_group INT DEFAULT 0,
    line_filter_id BIGINT,
    FOREIGN KEY (line_filter_id) REFERENCES gfr_line_filters(id) ON DELETE CASCADE
);

-- Step 2: Migrate existing legacy line filter data to new multi-filter rules
-- This creates equivalent rules from the old single-filter configuration
INSERT INTO gfr_line_filter_rules (line_filter_id, type, value, enabled, priority, regex_flags, capture_group)
SELECT 
    id,
    CASE 
        -- Map old lineIdentifierType to new type
        WHEN line_identifier_type = 'starts_with' THEN 'starts_with'
        WHEN line_identifier_type = 'ends_with' THEN 'ends_with'
        WHEN line_identifier_type = 'contains' THEN 'contains'
        WHEN line_identifier_type = 'not_contains' THEN 'not_contains'
        WHEN line_identifier_type = 'regex' THEN 'matches'
        WHEN line_identifier_type = 'all' THEN 'not_empty'
        ELSE 'not_empty'
    END as type,
    COALESCE(line_identifier_value, ''),
    TRUE,
    2, -- Set priority 2 for content filters
    '',
    0
FROM gfr_line_filters
WHERE line_identifier_type IS NOT NULL 
  AND line_identifier_type != ''
  AND line_identifier_type != 'all';

-- Step 3: Add skip header rules for existing configurations
INSERT INTO gfr_line_filter_rules (line_filter_id, type, value, enabled, priority, regex_flags, capture_group)
SELECT 
    id,
    'skip_header',
    CAST(skip_header_lines AS CHAR),
    TRUE,
    1, -- Priority 1 for header skipping (should run first)
    '',
    0
FROM gfr_line_filters
WHERE skip_header_lines IS NOT NULL AND skip_header_lines > 0;

-- Step 4: Add skip footer rules for existing configurations
INSERT INTO gfr_line_filter_rules (line_filter_id, type, value, enabled, priority, regex_flags, capture_group)
SELECT 
    id,
    'skip_footer',
    CAST(skip_footer_lines AS CHAR),
    TRUE,
    99, -- Priority 99 for footer skipping (should run last)
    '',
    0
FROM gfr_line_filters
WHERE skip_footer_lines IS NOT NULL AND skip_footer_lines > 0;

-- Step 5: Drop legacy columns (OPTIONAL - uncomment if you want to remove old columns)
-- ALTER TABLE gfr_line_filters DROP COLUMN line_identifier_type;
-- ALTER TABLE gfr_line_filters DROP COLUMN line_identifier_value;
-- ALTER TABLE gfr_line_filters DROP COLUMN skip_header_lines;
-- ALTER TABLE gfr_line_filters DROP COLUMN skip_footer_lines;

-- Note: The columns are left in place for backward compatibility during transition
-- You can drop them once you've verified all configurations work with the new system
