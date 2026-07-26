-- Migration: V1_079_ADD_ACCOMMODATION
-- Purpose: Add accommodation lookup category and default values

INSERT INTO master_common_lookup (category_code, lookup_value, is_active, created_date_time, created_by, updated_date_time, updated_by)
VALUES 
    ('ACCOMMODATION', 'Hostel', true, CURRENT_TIMESTAMP, 1, CURRENT_TIMESTAMP, 1),
    ('ACCOMMODATION', 'PG', true, CURRENT_TIMESTAMP, 1, CURRENT_TIMESTAMP, 1),
    ('ACCOMMODATION', 'Rental House', true, CURRENT_TIMESTAMP, 1, CURRENT_TIMESTAMP, 1),
    ('ACCOMMODATION', 'Own House', true, CURRENT_TIMESTAMP, 1, CURRENT_TIMESTAMP, 1);
