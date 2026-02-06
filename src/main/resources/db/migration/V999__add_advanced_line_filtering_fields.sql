-- Add new columns to gfr_line_filter_rules table
ALTER TABLE gfr_line_filter_rules
ADD COLUMN apply_to VARCHAR(20) DEFAULT 'entire_line' COMMENT 'Scope: entire_line | column',
ADD COLUMN column_index INT NULL COMMENT 'Zero-based column position when applyTo=column',
ADD COLUMN negate BOOLEAN DEFAULT FALSE COMMENT 'Invert the match result',
ADD COLUMN logic_operator VARCHAR(10) DEFAULT 'AND' COMMENT 'How to combine with next filter: AND | OR',
ADD COLUMN group_id VARCHAR(50) NULL COMMENT 'For grouping filters (future use)',
ADD COLUMN group_logic VARCHAR(10) NULL COMMENT 'Logic within group: AND | OR (future use)',
ADD COLUMN action VARCHAR(10) DEFAULT 'INCLUDE' COMMENT 'Action when matched: INCLUDE | EXCLUDE',
ADD COLUMN case_sensitive BOOLEAN DEFAULT TRUE COMMENT 'Case-sensitive text matching',
ADD COLUMN description VARCHAR(500) NULL COMMENT 'Human-readable documentation';

-- Update existing rows to have default values
UPDATE gfr_line_filter_rules
SET apply_to = 'entire_line',
    negate = FALSE,
    logic_operator = 'AND',
    case_sensitive = TRUE
WHERE apply_to IS NULL;

-- Set action to EXCLUDE for skip filters
UPDATE gfr_line_filter_rules
SET action = 'EXCLUDE'
WHERE type IN ('skip_header', 'skip_footer')
  AND action IS NULL;

-- Set action to INCLUDE for all other filters
UPDATE gfr_line_filter_rules
SET action = 'INCLUDE'
WHERE type NOT IN ('skip_header', 'skip_footer')
  AND action IS NULL;

-- Migrate legacy not_* types
-- not_contains → contains + negate=true
UPDATE gfr_line_filter_rules
SET type = 'contains',
    negate = TRUE
WHERE type = 'not_contains';

-- not_equals → equals + negate=true
UPDATE gfr_line_filter_rules
SET type = 'equals',
    negate = TRUE
WHERE type = 'not_equals';

-- not_matches → matches + negate=true
UPDATE gfr_line_filter_rules
SET type = 'matches',
    negate = TRUE
WHERE type = 'not_matches';

-- not_empty → is_empty + negate=true
UPDATE gfr_line_filter_rules
SET type = 'is_empty',
    negate = TRUE
WHERE type = 'not_empty'; 
 
COMMIT;
