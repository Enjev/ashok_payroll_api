-- Ensure salary_type column is INTEGER with proper constraints
-- This migration handles the conversion from VARCHAR to INTEGER if needed

-- Check if we need to convert salary_type from VARCHAR to INTEGER
DO $$
DECLARE
    column_type varchar;
BEGIN
    -- Get the current column type
    SELECT data_type INTO column_type
    FROM information_schema.columns
    WHERE table_name = 'master_salary_category' AND column_name = 'salary_type';
    
    -- If it's still VARCHAR, convert it to INTEGER
    IF column_type = 'character varying' THEN
        -- Add temporary column
        ALTER TABLE master_salary_category ADD COLUMN IF NOT EXISTS salary_type_int INTEGER;
        
        -- Convert existing values
        UPDATE master_salary_category
        SET salary_type_int = salary_type::INTEGER
        WHERE salary_type_int IS NULL AND salary_type ~ '^\d+$';
        
        -- Map textual values to lookup ids
        UPDATE master_salary_category c
        SET salary_type_int = l.lookup_id
        FROM master_common_lookup l
        WHERE c.salary_type_int IS NULL
          AND c.salary_type IS NOT NULL
          AND trim(lower(c.salary_type)) = lower(l.lookup_value);
        
        -- Drop constraints
        ALTER TABLE master_salary_category DROP CONSTRAINT IF EXISTS fk_salary_category_salary_type;
        
        -- Drop old column and rename
        ALTER TABLE master_salary_category DROP COLUMN IF EXISTS salary_type;
        ALTER TABLE master_salary_category RENAME COLUMN salary_type_int TO salary_type;
    END IF;
    
    -- Add FK constraint if not exists
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints 
        WHERE table_name = 'master_salary_category' AND constraint_name = 'fk_salary_category_salary_type'
    ) THEN
        ALTER TABLE master_salary_category
            ADD CONSTRAINT fk_salary_category_salary_type
                FOREIGN KEY (salary_type) REFERENCES master_common_lookup(lookup_id);
    END IF;
    
    -- Create index if not exists
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes 
        WHERE tablename = 'master_salary_category' AND indexname = 'idx_salary_cat_salary_type'
    ) THEN
        CREATE INDEX idx_salary_cat_salary_type ON master_salary_category(salary_type);
    END IF;
END $$;
