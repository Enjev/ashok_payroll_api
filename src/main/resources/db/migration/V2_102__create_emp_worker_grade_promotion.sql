-- V2_102 — Worker Grade Promotion Table and Permissions

CREATE TABLE IF NOT EXISTS emp_worker_grade_promotion (
    id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    request_date DATE NOT NULL,
    current_grade_id INT NOT NULL REFERENCES master_work_grade(work_grade_id),
    proposed_grade_id INT NOT NULL REFERENCES master_work_grade(work_grade_id),
    current_skill VARCHAR(50),
    proposed_skill VARCHAR(50) NOT NULL,
    current_base_salary NUMERIC(15, 2),
    proposed_base_salary NUMERIC(15, 2),
    current_increment NUMERIC(15, 2),
    proposed_increment NUMERIC(15, 2),
    current_total_salary NUMERIC(15, 2),
    proposed_total_salary NUMERIC(15, 2),
    attendance_90d_pct NUMERIC(5, 2),
    total_logged_shifts INT,
    expected_shifts INT,
    avg_efficiency_90d NUMERIC(5, 2),
    worthiness_pct NUMERIC(5, 2),
    not_recommended_pct NUMERIC(5, 2),
    recommendation_status VARCHAR(50),
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING_SUPERVISOR',
    current_level INT NOT NULL DEFAULT 1,
    rejection_reason TEXT,
    rejected_by VARCHAR(50),
    rejected_at TIMESTAMP,
    supervisor_emp_no VARCHAR(50),
    supervisor_notes TEXT,
    supervisor_action_at TIMESTAMP,
    manager_emp_no VARCHAR(50),
    manager_notes TEXT,
    manager_action_at TIMESTAMP,
    gm_emp_no VARCHAR(50),
    gm_notes TEXT,
    gm_action_at TIMESTAMP,
    md_emp_no VARCHAR(50),
    md_notes TEXT,
    md_action_at TIMESTAMP,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE TABLE IF NOT EXISTS emp_worker_promotion_additional_grades (
    promotion_id BIGINT NOT NULL REFERENCES emp_worker_grade_promotion(id) ON DELETE CASCADE,
    work_grade_id INT NOT NULL REFERENCES master_work_grade(work_grade_id),
    PRIMARY KEY (promotion_id, work_grade_id)
);

CREATE INDEX IF NOT EXISTS idx_worker_prom_emp ON emp_worker_grade_promotion(emp_no);
CREATE INDEX IF NOT EXISTS idx_worker_prom_status ON emp_worker_grade_promotion(status);
CREATE INDEX IF NOT EXISTS idx_worker_prom_level ON emp_worker_grade_promotion(current_level);

-- Permissions
SELECT setval(
    pg_get_serial_sequence('auth_permission', 'perm_id'),
    GREATEST(COALESCE((SELECT MAX(perm_id) FROM auth_permission), 0), 1),
    true);

INSERT INTO auth_permission (perm_code, perm_group, description) VALUES
    ('WORKER_PROMOTION:CREATE', 'EMPLOYEE', 'Initiate worker grade promotion request'),
    ('WORKER_PROMOTION:VIEW', 'EMPLOYEE', 'View worker grade promotion pipeline and requests'),
    ('WORKER_PROMOTION:APPROVE', 'EMPLOYEE', 'Approve or reject worker grade promotion requests')
ON CONFLICT (perm_code) DO NOTHING;

INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code IN ('SUPER_ADMIN', 'ADMIN', 'HR_ADMIN', 'GENERAL MANAGER', 'SUPERVISIOR')
  AND p.perm_code IN ('WORKER_PROMOTION:CREATE', 'WORKER_PROMOTION:VIEW', 'WORKER_PROMOTION:APPROVE')
ON CONFLICT DO NOTHING;
