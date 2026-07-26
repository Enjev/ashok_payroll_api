-- Add district as FK to master_geo_tree to match state/country pattern

ALTER TABLE emp_contact_detail 
ADD COLUMN district_geo_fk INTEGER REFERENCES master_geo_tree(geo_id);

COMMENT ON COLUMN emp_contact_detail.district_geo_fk IS 'District from contact form - FK to master_geo_tree';
