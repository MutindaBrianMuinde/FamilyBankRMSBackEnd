-- Migration to update rates_configs rate_type check constraint
-- to match the RateType enum values in the application.
-- Date: 2026-04-15

-- Drop the existing check constraint
ALTER TABLE rates_configs
    DROP CONSTRAINT IF EXISTS rates_configs_rate_type_check;

-- Re-add the constraint with all valid RateType enum values
ALTER TABLE rates_configs
    ADD CONSTRAINT rates_configs_rate_type_check
        CHECK (rate_type::text = ANY (ARRAY[
            'COMMISSION'::character varying,
            'EXCESS_DUTY'::character varying,
            'EXCHANGE'::character varying,
            'WITHHOLDING'::character varying,
            'HEAD_OFFICE'::character varying,
            'MARKET_SHARE'::character varying,
            'SETTLEMENT'::character varying
        ]::text[]));
