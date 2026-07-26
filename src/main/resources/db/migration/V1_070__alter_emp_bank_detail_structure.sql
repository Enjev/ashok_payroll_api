-- Refactor emp_bank_detail table to decouple from master_bank_branch
-- Strategy: Add bank_id, migrate data based on existing branch usage, then drop branch FK

DO $$
BEGIN
    -- 1. Ensure master_bank exists and has bank_id
    IF NOT EXISTS (SELECT FROM information_schema.tables WHERE table_name = 'master_bank') THEN
        RAISE EXCEPTION 'Table master_bank does not exist. Please check previous migrations.';
    END IF;

    IF NOT EXISTS (SELECT FROM information_schema.columns WHERE table_name = 'master_bank' AND column_name = 'bank_id') THEN
        -- If bank_id is missing but we have 'id', we assume 'id' is the PK
        IF EXISTS (SELECT FROM information_schema.columns WHERE table_name = 'master_bank' AND column_name = 'id') THEN
             RAISE NOTICE 'Renaming id to bank_id in master_bank to match entity definition';
             ALTER TABLE master_bank RENAME COLUMN id TO bank_id;
        ELSE
             RAISE EXCEPTION 'Column bank_id missing in master_bank and no candidate replacement found.';
        END IF;
    END IF;

    -- 2. Add bank_id column to emp_bank_detail
    IF NOT EXISTS (SELECT FROM information_schema.columns WHERE table_name = 'emp_bank_detail' AND column_name = 'bank_id') THEN
        ALTER TABLE emp_bank_detail ADD COLUMN bank_id INTEGER;
    END IF;

    -- 3. Migrate existing data: derive bank_id from master_bank_branch via bank_registry_fk
    -- Only if bank_registry_fk exists
    IF EXISTS (SELECT FROM information_schema.columns WHERE table_name = 'emp_bank_detail' AND column_name = 'bank_registry_fk') THEN
        UPDATE emp_bank_detail ebd
        SET bank_id = (
            SELECT mbb.bank_id 
            FROM master_bank_branch mbb 
            WHERE mbb.branch_id = ebd.bank_registry_fk
        )
        WHERE ebd.bank_registry_fk IS NOT NULL;
    END IF;

    -- 4. Add FK constraint to master_bank
    -- Drop existing constraint if it exists to allow re-run
    BEGIN
        ALTER TABLE emp_bank_detail DROP CONSTRAINT IF EXISTS fk_emp_bank;
    EXCEPTION WHEN duplicate_object THEN
        NULL;
    END;

    ALTER TABLE emp_bank_detail
    ADD CONSTRAINT fk_emp_bank
    FOREIGN KEY (bank_id) REFERENCES master_bank(bank_id);

    -- 5. Drop the old foreign key constraint and column
    IF EXISTS (SELECT FROM information_schema.columns WHERE table_name = 'emp_bank_detail' AND column_name = 'bank_registry_fk') THEN
        -- Drop constraint first (try to find name or just drop column cascade)
        ALTER TABLE emp_bank_detail DROP COLUMN bank_registry_fk CASCADE;
    END IF;

    -- 6. Ensure other columns exist
    IF NOT EXISTS (SELECT FROM information_schema.columns WHERE table_name = 'emp_bank_detail' AND column_name = 'branch_name') THEN
        ALTER TABLE emp_bank_detail ADD COLUMN branch_name VARCHAR(100);
    END IF;
    
    IF NOT EXISTS (SELECT FROM information_schema.columns WHERE table_name = 'emp_bank_detail' AND column_name = 'ifsc_code') THEN
        ALTER TABLE emp_bank_detail ADD COLUMN ifsc_code VARCHAR(11);
    END IF;

    -- 7. Add index
    CREATE INDEX IF NOT EXISTS idx_emp_bank_bank_id ON emp_bank_detail(bank_id);

END $$;
