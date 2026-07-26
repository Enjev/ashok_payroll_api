-- =====================================================
-- COMPLETE BANK BRANCH SETUP: Safe migration that handles all scenarios
-- Combines V1_063 + V1_064 functionality safely
-- =====================================================

-- PHASE 1: Ensure master_bank table exists and is populated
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

-- Step 3: Check if we need to work with master_fin_registry OR master_bank_branch
DO $$ 
DECLARE
    table_exists BOOLEAN := FALSE;
    branch_table_exists BOOLEAN := FALSE;
BEGIN 
    -- Check if master_fin_registry exists
    SELECT EXISTS (
        SELECT FROM information_schema.tables 
        WHERE table_name = 'master_fin_registry'
    ) INTO table_exists;
    
    -- Check if master_bank_branch already exists
    SELECT EXISTS (
        SELECT FROM information_schema.tables 
        WHERE table_name = 'master_bank_branch'
    ) INTO branch_table_exists;
    
    -- If master_bank_branch already exists, we're done
    IF branch_table_exists THEN
        RAISE NOTICE 'master_bank_branch already exists, migration complete';
        RETURN;
    END IF;
    
    -- If master_fin_registry doesn't exist, create master_bank_branch from scratch
    IF NOT table_exists THEN
        CREATE TABLE master_bank_branch (
            branch_id SERIAL PRIMARY KEY,
            bank_id INTEGER NOT NULL,
            branch_name VARCHAR(255) NOT NULL,
            ifsc_code VARCHAR(20) NOT NULL UNIQUE,
            is_active BOOLEAN DEFAULT TRUE NOT NULL,
            created_by VARCHAR(100),
            created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
            updated_by VARCHAR(100),
            updated_date_time TIMESTAMP,
            CONSTRAINT fk_bank_branch_bank FOREIGN KEY (bank_id) REFERENCES master_bank(bank_id)
        );
        
        CREATE INDEX idx_bank_branch_bank_id ON master_bank_branch(bank_id);
        CREATE INDEX idx_bank_branch_active ON master_bank_branch(is_active);
        CREATE INDEX idx_bank_branch_ifsc ON master_bank_branch(ifsc_code);
        
        RAISE NOTICE 'Created master_bank_branch table from scratch';
        RETURN;
    END IF;
    
    -- If master_fin_registry exists, process it
    RAISE NOTICE 'Processing existing master_fin_registry table';
    
    -- Add bank_id column if it doesn't exist
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='master_fin_registry' AND column_name='bank_id') THEN
        ALTER TABLE master_fin_registry ADD COLUMN bank_id INTEGER;
        RAISE NOTICE 'Added bank_id column to master_fin_registry';
    END IF;
    
    -- Populate master_bank with unique bank names if it's empty
    IF NOT EXISTS (SELECT 1 FROM master_bank) THEN
        INSERT INTO master_bank (bank_name, created_by, created_date_time)
        SELECT DISTINCT 
            COALESCE(bank_name, 'Unknown Bank'),
            COALESCE(created_by, 'MIGRATION'),
            COALESCE(MIN(created_date_time), CURRENT_TIMESTAMP)
        FROM master_fin_registry
        WHERE bank_name IS NOT NULL
        GROUP BY bank_name, created_by;
        RAISE NOTICE 'Populated master_bank table';
    END IF;
    
    -- Update bank_id for all records that don't have it
    UPDATE master_fin_registry fr
    SET bank_id = (
        SELECT mb.bank_id FROM master_bank mb 
        WHERE LOWER(TRIM(mb.bank_name)) = LOWER(TRIM(fr.bank_name)) LIMIT 1
    )
    WHERE fr.bank_id IS NULL AND fr.bank_name IS NOT NULL;
    
    -- Handle records without bank_name by creating a default bank
    IF EXISTS (SELECT 1 FROM master_fin_registry WHERE bank_id IS NULL) THEN
        INSERT INTO master_bank (bank_name, created_by, created_date_time) 
        VALUES ('Unknown Bank', 'MIGRATION', CURRENT_TIMESTAMP)
        ON CONFLICT (bank_name) DO NOTHING;
        
        UPDATE master_fin_registry fr
        SET bank_id = (SELECT bank_id FROM master_bank WHERE bank_name = 'Unknown Bank')
        WHERE fr.bank_id IS NULL;
    END IF;
    
    -- Fix missing data
    UPDATE master_fin_registry SET branch_name = COALESCE(branch_name, 'Main Branch') WHERE branch_name IS NULL OR branch_name = '';
    UPDATE master_fin_registry SET ifsc_code = COALESCE(ifsc_code, 'XXXX0' || LPAD(registry_id::text, 6, '0')) WHERE ifsc_code IS NULL OR ifsc_code = '';
    
    -- Add is_active column if not exists
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='master_fin_registry' AND column_name='is_active') THEN
        ALTER TABLE master_fin_registry ADD COLUMN is_active BOOLEAN DEFAULT TRUE NOT NULL;
    END IF;
    
    -- Clean up old columns
    ALTER TABLE master_fin_registry DROP COLUMN IF EXISTS parent_registry_id;
    ALTER TABLE master_fin_registry DROP COLUMN IF EXISTS registry_type; 
    ALTER TABLE master_fin_registry DROP COLUMN IF EXISTS bank_name;
    
    -- Drop existing constraints and indexes before rename
    ALTER TABLE emp_bank_detail DROP CONSTRAINT IF EXISTS emp_bank_detail_bank_registry_fk_fkey;
    ALTER TABLE master_fin_registry DROP CONSTRAINT IF EXISTS fk_fin_registry_bank;
    DROP INDEX IF EXISTS idx_fin_registry_bank_id;
    DROP INDEX IF EXISTS idx_fin_registry_active;
    
    -- Rename the table
    ALTER TABLE master_fin_registry RENAME TO master_bank_branch;
    
    -- Rename registry_id column to branch_id
    ALTER TABLE master_bank_branch RENAME COLUMN registry_id TO branch_id;
    
    -- Rename the primary key sequence
    ALTER SEQUENCE IF EXISTS master_fin_registry_registry_id_seq RENAME TO master_bank_branch_branch_id_seq;
    
    -- Add constraints
    ALTER TABLE master_bank_branch
    ADD CONSTRAINT fk_bank_branch_bank 
    FOREIGN KEY (bank_id) REFERENCES master_bank(bank_id);
    
    -- Update foreign key reference from emp_bank_detail
    ALTER TABLE emp_bank_detail
    ADD CONSTRAINT fk_emp_bank_detail_branch
    FOREIGN KEY (bank_registry_fk) REFERENCES master_bank_branch(branch_id);
    
    -- Create new indexes
    CREATE INDEX idx_bank_branch_bank_id ON master_bank_branch(bank_id);
    CREATE INDEX idx_bank_branch_active ON master_bank_branch(is_active);
    CREATE INDEX idx_bank_branch_ifsc ON master_bank_branch(ifsc_code);
    
    RAISE NOTICE 'Successfully migrated master_fin_registry to master_bank_branch';
    
END $$;

-- Step 4: Add comments for documentation
COMMENT ON TABLE master_bank IS 'Parent bank entities - contains unique bank names';

DO $$
BEGIN
    IF EXISTS (SELECT FROM information_schema.tables WHERE table_name = 'master_bank_branch') THEN
        COMMENT ON TABLE master_bank_branch IS 'Bank branches with IFSC codes - each branch belongs to a bank via bank_id FK';
        COMMENT ON COLUMN master_bank_branch.branch_id IS 'Primary key - unique branch identifier';
        COMMENT ON COLUMN master_bank_branch.bank_id IS 'FK to master_bank - the parent bank this branch belongs to';
        COMMENT ON COLUMN master_bank_branch.branch_name IS 'Branch name/location';
        COMMENT ON COLUMN master_bank_branch.ifsc_code IS 'IFSC code for this branch';
    END IF;
END $$;