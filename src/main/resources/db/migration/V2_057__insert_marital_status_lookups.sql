-- V2_057: Insert MARITAL_STATUS lookups into master_common_lookup

INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('MARITAL_STATUS', 'Single',               true),
('MARITAL_STATUS', 'Married',              true),
('MARITAL_STATUS', 'Divorced',             true),
('MARITAL_STATUS', 'Widowed',              true),
('GENDER', 'Male',                         true),
('GENDER', 'Female',                       true),
('GENDER', 'Prefer not to say',            true)
ON CONFLICT DO NOTHING;
