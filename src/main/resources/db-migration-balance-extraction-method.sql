-- Migration: Update balance_rule extraction_method CHECK constraint
-- to include all current BalanceExtractionMethod enum values.
-- Hibernate ddl-auto: update does NOT modify existing CHECK constraints,
-- so this manual migration is required when new enum values are added.

ALTER TABLE balance_rule DROP CONSTRAINT IF EXISTS balance_rule_extraction_method_check;

ALTER TABLE balance_rule ADD CONSTRAINT balance_rule_extraction_method_check
    CHECK (extraction_method IN (
        'RUNNING_BALANCE',
        'STATIC_VALUE',
        'ROW_IDENTIFIER',
        'CALCULATION',
        'CALCULATE_FROM_TRANSACTIONS',
        'DATABASE_QUERY_BALANCE',
        'REGEX_EXTRACTION',
        'XML_EXTRACTION'
    ));
