INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('LOAN_TYPE', 'Salary Advance', true),
('LOAN_TYPE', 'Personal Loan', true),
('LOAN_TYPE', 'Vehicle Loan', true),
('LOAN_TYPE', 'Home Loan', true),
('LOAN_TYPE', 'Education Loan', true)
ON CONFLICT DO NOTHING;

INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('POI_DOC_TYPE', 'LIC Premium Receipt', true),
('POI_DOC_TYPE', 'PPF Account Statement', true),
('POI_DOC_TYPE', 'ELSS Statement', true),
('POI_DOC_TYPE', 'Home Loan Certificate', true),
('POI_DOC_TYPE', 'Tuition Fee Receipt', true),
('POI_DOC_TYPE', 'Health Insurance Premium', true),
('POI_DOC_TYPE', 'Rent Receipt', true),
('POI_DOC_TYPE', 'NPS Statement', true)
ON CONFLICT DO NOTHING;
