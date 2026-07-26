-- Fix salary_type column type on master_salary_category
-- Convert legacy VARCHAR salary_type values to INTEGER lookup_id
-- Adds FK to master_common_lookup.lookup_id and supporting index

-- 1) Add a temporary integer column to stage converted values
ALTER TABLE master_salary_category
    ADD COLUMN IF NOT EXISTS salary_type_int INTEGER;

-- 2) Migrate numeric string values directly
UPDATE master_salary_category
SET salary_type_int = salary_type::INTEGER
WHERE salary_type_int IS NULL
  AND salary_type ~ '^\d+$';

-- 3) Map textual values to lookup ids using lookup_value (case-insensitive)
UPDATE master_salary_category c
SET salary_type_int = l.lookup_id
FROM master_common_lookup l
WHERE c.salary_type_int IS NULL
  AND c.salary_type IS NOT NULL
  AND trim(lower(c.salary_type)) = lower(l.lookup_value);

-- 4) Drop any existing FK on salary_type before renaming
ALTER TABLE master_salary_category
    DROP CONSTRAINT IF EXISTS fk_salary_category_salary_type;

-- 5) Drop old column and rename staged column
ALTER TABLE master_salary_category
    DROP COLUMN IF EXISTS salary_type;

ALTER TABLE master_salary_category
    RENAME COLUMN salary_type_int TO salary_type;

-- 6) Add FK constraint and index for lookups
ALTER TABLE master_salary_category
    ADD CONSTRAINT fk_salary_category_salary_type
        FOREIGN KEY (salary_type) REFERENCES master_common_lookup(lookup_id);

CREATE INDEX IF NOT EXISTS idx_salary_cat_salary_type
    ON master_salary_category(salary_type);
