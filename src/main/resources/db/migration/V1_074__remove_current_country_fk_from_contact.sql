-- Remove redundant current_country_fk column from emp_contact_detail table
-- The country_geo_fk column is sufficient for storing country information

ALTER TABLE emp_contact_detail 
DROP COLUMN IF EXISTS current_country_fk;
