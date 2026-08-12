-- V2_056: Insert FAMILY_RELATION lookups into master_common_lookup

INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('FAMILY_RELATION', 'Spouse',               true),
('FAMILY_RELATION', 'Father',               true),
('FAMILY_RELATION', 'Mother',               true),
('FAMILY_RELATION', 'Son',                  true),
('FAMILY_RELATION', 'Daughter',             true),
('FAMILY_RELATION', 'Brother',              true),
('FAMILY_RELATION', 'Sister',               true),
('FAMILY_RELATION', 'Father-in-Law',        true),
('FAMILY_RELATION', 'Mother-in-Law',        true),
('FAMILY_RELATION', 'Brother-in-Law',       true),
('FAMILY_RELATION', 'Sister-in-Law',        true),
('FAMILY_RELATION', 'Son-in-Law',           true),
('FAMILY_RELATION', 'Daughter-in-Law',      true),
('FAMILY_RELATION', 'Grandfather',          true),
('FAMILY_RELATION', 'Grandmother',          true),
('FAMILY_RELATION', 'Grandson',             true),
('FAMILY_RELATION', 'Granddaughter',        true),
('FAMILY_RELATION', 'Uncle',                true),
('FAMILY_RELATION', 'Aunt',                 true),
('FAMILY_RELATION', 'Nephew',               true),
('FAMILY_RELATION', 'Niece',               true),
('FAMILY_RELATION', 'Cousin',               true),
('FAMILY_RELATION', 'Guardian',             true),
('FAMILY_RELATION', 'Other',                true)
ON CONFLICT DO NOTHING;
