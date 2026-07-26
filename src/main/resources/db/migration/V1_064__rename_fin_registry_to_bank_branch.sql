-- =====================================================
-- COMBINED MIGRATION: Complete V1_063 + V1_064 transformations
-- Split banks from master_fin_registry AND rename to master_bank_branch
-- =====================================================

-- PHASE 1: Complete V1_063 functionality (in case it didn't run)
-- =====================================================

-- Step 1: Create master_bank table if it doesn't exist
CREATE TABLE IF NOT EXISTS master_bank (
    bank_id SERIAL PRIMARY KEY,
    bank_name VARCHAR(255) NOT NULL UNIQUE,
    bank_code VARCHAR(10),
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

-- Step 2: Create indexes if they don't exist
CREATE INDEX IF NOT EXISTS idx_bank_name ON master_bank(bank_name);
CREATE INDEX IF NOT EXISTS idx_bank_active ON master_bank(is_active);

-- Step 3: Add bank_id column if it doesn't exist
DO $$ 
BEGIN 
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='master_fin_registry' AND column_name='bank_id') THEN
        ALTER TABLE master_fin_registry ADD COLUMN bank_id INTEGER;
    END IF;
END $$;

-- Step 4: Populate master_bank with unique bank names if empty
INSERT INTO master_bank (bank_name, created_by, created_date_time)
SELECT DISTINCT 
    bank_name,
    COALESCE(created_by, 'MIGRATION'),
    COALESCE(MIN(created_date_time), CURRENT_TIMESTAMP)
FROM master_fin_registry
WHERE bank_name IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM master_bank)
GROUP BY bank_name, created_by;

-- Step 5: Update bank_id for all records
UPDATE master_fin_registry fr
SET bank_id = (
    SELECT mb.bank_id FROM master_bank mb 
    WHERE LOWER(TRIM(mb.bank_name)) = LOWER(TRIM(fr.bank_name)) LIMIT 1
)
WHERE fr.bank_id IS NULL AND fr.bank_name IS NOT NULL;

-- Step 6: Handle missing data
UPDATE master_fin_registry SET branch_name = COALESCE(branch_name, 'Main Branch') WHERE branch_name IS NULL OR branch_name = '';
UPDATE master_fin_registry SET ifsc_code = COALESCE(ifsc_code, 'XXXX0' || LPAD(registry_id::text, 6, '0')) WHERE ifsc_code IS NULL OR ifsc_code = '';

-- Step 7: Add is_active column if not exists
DO $$ 
BEGIN 
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='master_fin_registry' AND column_name='is_active') THEN
        ALTER TABLE master_fin_registry ADD COLUMN is_active BOOLEAN DEFAULT TRUE NOT NULL;
    END IF;
END $$;

-- Step 8: Clean up old columns if they exist
ALTER TABLE master_fin_registry DROP COLUMN IF EXISTS parent_registry_id;
ALTER TABLE master_fin_registry DROP COLUMN IF EXISTS registry_type; 
ALTER TABLE master_fin_registry DROP COLUMN IF EXISTS bank_name;

-- PHASE 2: V1_064 Rename functionality
-- =====================================================

-- Step 9: Drop existing constraints and indexes
ALTER TABLE emp_bank_detail DROP CONSTRAINT IF EXISTS emp_bank_detail_bank_registry_fk_fkey;
ALTER TABLE master_fin_registry DROP CONSTRAINT IF EXISTS fk_fin_registry_bank;
DROP INDEX IF EXISTS idx_fin_registry_bank_id;
DROP INDEX IF EXISTS idx_fin_registry_active;

-- Step 10: Rename the table
ALTER TABLE master_fin_registry RENAME TO master_bank_branch;

-- Step 11: Rename registry_id column to branch_id
ALTER TABLE master_bank_branch RENAME COLUMN registry_id TO branch_id;

-- Step 12: Rename the primary key sequence
ALTER SEQUENCE IF EXISTS master_fin_registry_registry_id_seq RENAME TO master_bank_branch_branch_id_seq;

-- Step 13: Add constraints
ALTER TABLE master_bank_branch
ADD CONSTRAINT fk_bank_branch_bank 
FOREIGN KEY (bank_id) REFERENCES master_bank(bank_id);

ALTER TABLE emp_bank_detail
ADD CONSTRAINT fk_emp_bank_detail_branch
FOREIGN KEY (bank_registry_fk) REFERENCES master_bank_branch(branch_id);

-- Step 14: Create new indexes
CREATE INDEX idx_bank_branch_bank_id ON master_bank_branch(bank_id);
CREATE INDEX idx_bank_branch_active ON master_bank_branch(is_active);
CREATE INDEX idx_bank_branch_ifsc ON master_bank_branch(ifsc_code);

-- Step 15: Update comments
COMMENT ON TABLE master_bank_branch IS 'Bank branches with IFSC codes - each branch belongs to a bank via bank_id FK';
COMMENT ON COLUMN master_bank_branch.branch_id IS 'Primary key - unique branch identifier';
COMMENT ON COLUMN master_bank_branch.bank_id IS 'FK to master_bank - the parent bank this branch belongs to';
COMMENT ON COLUMN master_bank_branch.branch_name IS 'Branch name/location';
COMMENT ON COLUMN master_bank_branch.ifsc_code IS 'IFSC code for this branch';
