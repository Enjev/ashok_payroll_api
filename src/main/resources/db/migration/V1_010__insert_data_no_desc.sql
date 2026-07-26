-- Insert sample entities (no description)
INSERT INTO sys_entity (entity_code, entity_name, is_active, created_at, created_by) VALUES
('ENT_001', 'Jeevan Technologies', true, CURRENT_TIMESTAMP, 1),
('ENT_002', 'Payroll Division', true, CURRENT_TIMESTAMP, 1),
('ENT_003', 'HR Department', true, CURRENT_TIMESTAMP, 1)
ON CONFLICT (entity_code) DO NOTHING;
