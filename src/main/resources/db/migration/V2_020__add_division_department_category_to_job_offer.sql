ALTER TABLE recruitment_job_offer
ADD COLUMN IF NOT EXISTS designation_fk INT,
ADD COLUMN IF NOT EXISTS division_fk INT,
ADD COLUMN IF NOT EXISTS department_fk INT,
ADD COLUMN IF NOT EXISTS category_fk INT,
ADD COLUMN IF NOT EXISTS pf_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS esi_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS travel_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS food_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS residence_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS bonus_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS gratuity_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS earned_leave_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS casual_leave_details VARCHAR(500),
ADD COLUMN IF NOT EXISTS insurance_details VARCHAR(500);

-- Drop old plain text columns if they exist
ALTER TABLE recruitment_job_offer
DROP COLUMN IF EXISTS designation,
DROP COLUMN IF EXISTS division,
DROP COLUMN IF EXISTS department,
DROP COLUMN IF EXISTS category;

-- Add FK constraints
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.table_constraints WHERE constraint_name = 'fk_offer_designation') THEN
        ALTER TABLE recruitment_job_offer ADD CONSTRAINT fk_offer_designation FOREIGN KEY (designation_fk) REFERENCES master_common_lookup(lookup_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.table_constraints WHERE constraint_name = 'fk_offer_division') THEN
        ALTER TABLE recruitment_job_offer ADD CONSTRAINT fk_offer_division FOREIGN KEY (division_fk) REFERENCES master_common_lookup(lookup_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.table_constraints WHERE constraint_name = 'fk_offer_department') THEN
        ALTER TABLE recruitment_job_offer ADD CONSTRAINT fk_offer_department FOREIGN KEY (department_fk) REFERENCES master_common_lookup(lookup_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.table_constraints WHERE constraint_name = 'fk_offer_category') THEN
        ALTER TABLE recruitment_job_offer ADD CONSTRAINT fk_offer_category FOREIGN KEY (category_fk) REFERENCES master_common_lookup(lookup_id);
    END IF;
END $$;
