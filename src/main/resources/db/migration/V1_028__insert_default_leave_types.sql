-- TAMS: Insert default leave types

INSERT INTO master_leave_type (
    leave_code, leave_name, is_paid, yearly_quota, 
    is_carry_forward, max_carry_forward_days, 
    is_encashable, max_encash_days,
    max_consecutive_days, min_days_notice, requires_attachment, is_active
) VALUES
-- Casual Leave
('CL', 'Casual Leave', TRUE, 12, FALSE, 0, FALSE, 0, 3, 1, FALSE, TRUE),

-- Sick Leave
('SL', 'Sick Leave', TRUE, 12, FALSE, 0, FALSE, 0, NULL, 0, TRUE, TRUE),

-- Earned/Privilege Leave
('EL', 'Earned Leave', TRUE, 15, TRUE, 30, TRUE, 15, NULL, 7, FALSE, TRUE),

-- Maternity Leave
('ML', 'Maternity Leave', TRUE, 182, FALSE, 0, FALSE, 0, NULL, 30, TRUE, TRUE),

-- Paternity Leave
('PL', 'Paternity Leave', TRUE, 15, FALSE, 0, FALSE, 0, 15, 7, TRUE, TRUE),

-- Compensatory Off
('CO', 'Compensatory Off', TRUE, 0, FALSE, 0, FALSE, 0, 2, 1, FALSE, TRUE),

-- Loss of Pay
('LOP', 'Loss of Pay', FALSE, 0, FALSE, 0, FALSE, 0, NULL, 0, FALSE, TRUE),

-- Optional Holiday
('OH', 'Optional Holiday', TRUE, 2, FALSE, 0, FALSE, 0, 1, 3, FALSE, TRUE),

-- Work From Home
('WFH', 'Work From Home', TRUE, 24, FALSE, 0, FALSE, 0, 5, 1, FALSE, TRUE),

-- Bereavement Leave
('BL', 'Bereavement Leave', TRUE, 5, FALSE, 0, FALSE, 0, 5, 0, TRUE, TRUE)

ON CONFLICT (leave_code) DO NOTHING;

