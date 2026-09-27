-- V2_113 — Manual punch-in approval
--
-- A manual attendance entry used to be applied the moment it was saved: raw punches written, the
-- day overridden, the month re-consolidated, all before anybody looked at it. It now waits here as
-- a request and only becomes attendance once it is approved. A pending request never touches
-- emp_attend_raw_punch or emp_attend_daily_summary, so nothing that reads those tables — the
-- attendance engine, reports, payroll — can see an entry nobody has approved yet.

CREATE TABLE IF NOT EXISTS emp_manual_punch_request (
    id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    attend_date DATE NOT NULL,
    branch_id INTEGER REFERENCES master_branch(branch_id),
    shift_id INTEGER REFERENCES master_shift(id),

    -- What the entry will change the day to once approved (mirrors ManualAttendanceRequest)
    proposed_status VARCHAR(30) NOT NULL,
    in_time TIME,
    out_time TIME,
    overtime_mins INT,
    permission_mins INT,
    on_duty_mins INT,
    remarks TEXT,

    -- The day as it stood when the request was raised, so the approver sees before and after
    current_status VARCHAR(30),
    current_first_in TIME,
    current_last_out TIME,
    current_work_hours NUMERIC(5, 2),
    current_punch_count INT,
    current_is_manual_override BOOLEAN,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    current_level INT NOT NULL DEFAULT 1,

    requested_by_emp_no VARCHAR(100),
    requested_at TIMESTAMP,

    approver_emp_no VARCHAR(100),
    approver_notes TEXT,
    approved_at TIMESTAMP,

    rejected_by VARCHAR(100),
    rejected_at TIMESTAMP,
    rejection_reason TEXT,

    applied_summary_id BIGINT REFERENCES emp_attend_daily_summary(summary_id),

    created_by VARCHAR(100),
    created_date_time TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,

    CONSTRAINT chk_manual_punch_req_status
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'))
);

CREATE INDEX IF NOT EXISTS idx_manual_punch_req_emp_date ON emp_manual_punch_request(emp_no, attend_date);
CREATE INDEX IF NOT EXISTS idx_manual_punch_req_status ON emp_manual_punch_request(status);

-- One pending request per worker per day. The service enforces the same rule; this is the
-- backstop against two submissions racing each other.
CREATE UNIQUE INDEX IF NOT EXISTS uq_manual_punch_req_pending
    ON emp_manual_punch_request(emp_no, attend_date)
    WHERE status = 'PENDING';

-- Permissions
SELECT setval(
    pg_get_serial_sequence('auth_permission', 'perm_id'),
    GREATEST(COALESCE((SELECT MAX(perm_id) FROM auth_permission), 0), 1),
    true);

INSERT INTO auth_permission (perm_code, perm_group, description) VALUES
    ('MANUAL_PUNCH:CREATE', 'ATTENDANCE', 'Raise a manual punch-in request for approval'),
    ('MANUAL_PUNCH:VIEW', 'ATTENDANCE', 'View manual punch-in requests and their approval history'),
    ('MANUAL_PUNCH:APPROVE', 'ATTENDANCE', 'Approve or reject manual punch-in requests')
ON CONFLICT (perm_code) DO NOTHING;

-- Everyone who could enter manual attendance before keeps being able to, and can see and decide
-- the requests. Narrowing APPROVE to specific roles is the follow-up role-based step.
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT DISTINCT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE (r.role_code IN ('SUPER_ADMIN', 'ADMIN')
       OR r.role_id IN (SELECT rp.role_id
                        FROM auth_role_permission rp
                        JOIN auth_permission ap ON ap.perm_id = rp.perm_id
                        WHERE ap.perm_code = 'ATTENDANCE:ADMIN'))
  AND p.perm_code IN ('MANUAL_PUNCH:CREATE', 'MANUAL_PUNCH:VIEW', 'MANUAL_PUNCH:APPROVE')
ON CONFLICT DO NOTHING;
