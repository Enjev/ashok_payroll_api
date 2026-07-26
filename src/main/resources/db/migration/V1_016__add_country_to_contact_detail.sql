-- Add country_geo_fk to emp_contact_detail table to store country from Form 7
-- This replaces the removed native_country_fk from emp_master

ALTER TABLE emp_contact_detail 
ADD COLUMN country_geo_fk INTEGER REFERENCES master_geo_tree(geo_id);

COMMENT ON COLUMN emp_contact_detail.country_geo_fk IS 'Country from contact form - FK to master_geo_tree';
