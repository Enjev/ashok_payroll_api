-- =====================================================
-- SIMPLE MIGRATION: Basic table rename approach
-- =====================================================

-- Check if master_bank_branch already exists (if so, we're done)
DO $$
BEGIN
    IF EXISTS (SELECT FROM information_schema.tables WHERE table_name = 'master_bank_branch') THEN
        RAISE NOTICE 'master_bank_branch already exists, skipping migration';
        RETURN;
    END IF;
    
    -- Create master_bank table if it doesn't exist
    IF NOT EXISTS (SELECT FROM information_schema.tables WHERE table_name = 'master_bank') THEN
        CREATE TABLE master_bank (
            bank_id SERIAL PRIMARY KEY,
            bank_name VARCHAR(255) NOT NULL UNIQUE,
            bank_code VARCHAR(10),
            is_active BOOLEAN DEFAULT TRUE NOT NULL,
            created_by VARCHAR(100),
            created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
            updated_by VARCHAR(100),
            updated_date_time TIMESTAMP
        );
        
        CREATE INDEX idx_bank_name ON master_bank(bank_name);
        CREATE INDEX idx_bank_active ON master_bank(is_active);
        
        -- Insert a default bank
        INSERT INTO master_bank (bank_name, created_by) VALUES ('Default Bank', 'MIGRATION');
    END IF;
    
    -- If master_fin_registry doesn't exist, create master_bank_branch with basic structure
    IF NOT EXISTS (SELECT FROM information_schema.tables WHERE table_name = 'master_fin_registry') THEN
        CREATE TABLE master_bank_branch (
            branch_id SERIAL PRIMARY KEY,
            bank_id INTEGER NOT NULL REFERENCES master_bank(bank_id),
            branch_name VARCHAR(255) NOT NULL,
            ifsc_code VARCHAR(20) NOT NULL UNIQUE,
            is_active BOOLEAN DEFAULT TRUE NOT NULL,
            created_by VARCHAR(100),
            created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
            updated_by VARCHAR(100),
            updated_date_time TIMESTAMP
        );
        
        CREATE INDEX idx_bank_branch_bank_id ON master_bank_branch(bank_id);
        CREATE INDEX idx_bank_branch_active ON master_bank_branch(is_active);
        CREATE INDEX idx_bank_branch_ifsc ON master_bank_branch(ifsc_code);
        
        RAISE NOTICE 'Created master_bank_branch from scratch';
        RETURN;
    END IF;
    
    RAISE NOTICE 'master_fin_registry exists, will proceed with rename';
END $$;