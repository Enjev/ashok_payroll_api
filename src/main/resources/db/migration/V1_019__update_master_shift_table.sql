-- TAMS: Create master_shift table if not exists and update with new fields

-- Create master_shift table if it doesn't exist (may have been created by Hibernate)
CREATE TABLE IF NOT EXISTS master_shift (
    id SERIAL PRIMARY KEY,
    shift_name VARCHAR(100) NOT NULL,
    start_time TIME,
    end_time TIME,
    in_punch_time TIME,
    grace_in_time TIME,
    out_punch_time TIME,
    grace_out_time TIME,
    shift_in_minutes INTEGER,
    status INTEGER,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

-- Add new columns to master_shift for TAMS
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS shift_code VARCHAR(20);
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS break_start_time TIME;
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS break_end_time TIME;
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS late_grace_mins INTEGER DEFAULT 0;
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS early_exit_grace_mins INTEGER DEFAULT 0;
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS is_active BOOLEAN DEFAULT TRUE;

-- Rename id column to shift_id if needed (PostgreSQL specific)
-- Note: This is handled by the entity mapping - JPA will use 'id' or 'shift_id' based on entity definition

-- Create unique index on shift_code (for new records)
CREATE UNIQUE INDEX IF NOT EXISTS idx_shift_code ON master_shift(shift_code) WHERE shift_code IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_shift_active ON master_shift(is_active);

-- Update existing records to have a generated shift_code if null
UPDATE master_shift 
SET shift_code = 'SHIFT-' || id 
WHERE shift_code IS NULL;

