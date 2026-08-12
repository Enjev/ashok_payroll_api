-- Insert Week Off Days into master_common_lookup
INSERT INTO master_common_lookup (category_code, lookup_value, is_active, created_by, created_date_time, updated_by, updated_date_time)
VALUES 
('WEEK_OFF', 'Sunday', true, 'system', CURRENT_TIMESTAMP, 'system', CURRENT_TIMESTAMP),
('WEEK_OFF', 'Monday', true, 'system', CURRENT_TIMESTAMP, 'system', CURRENT_TIMESTAMP),
('WEEK_OFF', 'Tuesday', true, 'system', CURRENT_TIMESTAMP, 'system', CURRENT_TIMESTAMP),
('WEEK_OFF', 'Wednesday', true, 'system', CURRENT_TIMESTAMP, 'system', CURRENT_TIMESTAMP),
('WEEK_OFF', 'Thursday', true, 'system', CURRENT_TIMESTAMP, 'system', CURRENT_TIMESTAMP),
('WEEK_OFF', 'Friday', true, 'system', CURRENT_TIMESTAMP, 'system', CURRENT_TIMESTAMP),
('WEEK_OFF', 'Saturday', true, 'system', CURRENT_TIMESTAMP, 'system', CURRENT_TIMESTAMP);
