-- =========================================================================================
-- STANDARDIZE MODULE PERMISSIONS (per-module entity catalog + canonical operations)
-- Migration: V2_114__standardize_module_permissions.sql
--
-- Seeds the full entity/operation catalog used by the frontend constants file
-- (src/constants/permissions.ts). Permission string format: ENTITY_CODE:OPERATION_NAME.
--
-- Rules followed:
--   * auth_operation has NO unique constraint on name  -> WHERE NOT EXISTS pattern (V2_023).
--   * auth_entity.entity_code is UNIQUE                -> NOT EXISTS guard (idempotent).
--   * auth_entity_operation has no unique pair guard   -> NOT EXISTS on (entity_id, operation_id).
--   * auth_role_entity_operation has UNIQUE(role_id, entity_operation_id) -> ON CONFLICT DO NOTHING.
--   * Legacy auth_permission rows are NOT touched (avoids perm_id sequence resync pitfall).
--   * Scope-view ops (VIEW_BRANCHWISE / VIEW_DIVISIONWISE / VIEW_DEPARTMENTWISE) are seeded
--     but granted to NO role by default; admins assign them via the Role Permission matrix.
-- =========================================================================================

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 0: Temp catalog tables (single source of truth for this migration)
-- ─────────────────────────────────────────────────────────────────────────────
CREATE TEMP TABLE tmp_perm_operation (op_name VARCHAR(100) PRIMARY KEY) ON COMMIT DROP;
CREATE TEMP TABLE tmp_perm_entity (entity_code VARCHAR(100) PRIMARY KEY, entity_name VARCHAR(255) NOT NULL) ON COMMIT DROP;
CREATE TEMP TABLE tmp_perm_pair (entity_code VARCHAR(100) NOT NULL, op_name VARCHAR(100) NOT NULL, PRIMARY KEY (entity_code, op_name)) ON COMMIT DROP;

INSERT INTO tmp_perm_operation (op_name) VALUES
('VIEW'), ('VIEW_ALL'), ('VIEW_OWN'),
('VIEW_BRANCHWISE'), ('VIEW_DIVISIONWISE'), ('VIEW_DEPARTMENTWISE'),
('CREATE'), ('UPDATE'), ('UPDATE_OWN'), ('DELETE'),
('EXPORT'), ('UPLOAD'), ('IMPORT'),
('APPROVE'), ('APPLY'), ('ASSIGN'), ('REVIEW'), ('ADMIN');

INSERT INTO tmp_perm_entity (entity_code, entity_name) VALUES
-- Dashboard
('DASHBOARD', 'Dashboard'),
('HR_OVERVIEW', 'HR Overview'),
('PERFORMANCE_DASHBOARD', 'Performance Dashboard'),
-- Employee
('EMPLOYEE', 'Employee'),
('WORKER_PROMOTION', 'Worker Promotion'),
('GRADE_ASSIGNMENT', 'Grade Assignment'),
('MACHINE_ASSIGNMENT', 'Machine Assignment'),
('EXIT_PROCESS', 'Exit Process'),
('PERFORMANCE_LOG', 'Performance Log'),
('HELPER', 'Helper'),
-- Attendance
('ATTENDANCE', 'Attendance'),
('ATTENDANCE_REGISTER', 'Attendance Register'),
('MONTHLY_SUMMARY', 'Monthly Attendance Summary'),
('UNREGISTERED_PUNCH', 'Unregistered Punches'),
('MANUAL_PUNCH', 'Manual Punch'),
('ATTENDANCE_DEVICE', 'Attendance Device'),
-- Leave
('LEAVE', 'Leave'),
('LEAVE_TYPE', 'Leave Type'),
('HOLIDAY', 'Holiday'),
('EARNED_LEAVE', 'Earned Leave'),
('LEAVE_BALANCE', 'Leave Balance'),
('LEAVE_REPORT', 'Leave Report'),
-- Overtime
('OVERTIME', 'Overtime'),
('OVERTIME_PAYMENT', 'Overtime Payment'),
('OVERTIME_REPORT', 'Overtime Report'),
-- On-duty / Permission (OD)
('ON_DUTY', 'On Duty'),
('PERMISSION_SETTINGS', 'Permission Settings'),
-- Shift
('SHIFT', 'Shift'),
('SHIFT_ROSTER', 'Shift Roster'),
-- Salary
('SALARY', 'Salary'),
('SALARY_ASSIGNMENT', 'Salary Assignment'),
('SALARY_INCREMENT', 'Salary Increment'),
('PAYROLL_RUN', 'Payroll Run'),
('PAYSLIP', 'Payslip'),
('BONUS', 'Bonus'),
('LOAN', 'Loan'),
('ALLOWANCE_DEDUCTION', 'Allowance & Deduction'),
('IT_DECLARATION', 'IT Declaration'),
('POI', 'Proof of Investment'),
('PAYMENT_DISTRIBUTION', 'Payment Distribution'),
('SALARY_CALCULATION_SETTINGS', 'Salary Calculation Settings'),
('SALARY_ABSTRACT', 'Salary Abstract'),
('SALARY_AUDIT', 'Salary Audit'),
-- Reports (one entity per report page)
('REPORT_ABSENTEEISM', 'Absenteeism Report'),
('REPORT_ALLOWANCE_DEDUCTION', 'Allowance Deduction Report'),
('REPORT_AUTOMATIC', 'Automatic Report'),
('REPORT_CURRENT_SALARY', 'Current Salary Report'),
('REPORT_MANUAL_ATTENDANCE', 'Manual Attendance Report'),
('REPORT_WORK_VALIDATION', 'Work Validation Report'),
-- Payroll Settings (one entity per settings page)
('BRANCH', 'Branch'),
('COMPANY', 'Company'),
('COMPANY_BANK_ACCOUNT', 'Company Bank Account'),
('ORGANIZATION', 'Organization'),
('KYC_CATEGORY', 'KYC Category'),
('LANGUAGE', 'Language'),
('COUNTRY', 'Country'),
('STATE', 'State'),
('DISTRICT', 'District'),
('NATIONALITY', 'Nationality'),
('PREVIOUS_EMPLOYER', 'Previous Employer'),
('RECOMMENDATION', 'Recommendation'),
('RELIGION', 'Religion'),
('SKILL', 'Skill'),
('UNIVERSITY', 'University'),
('EDUCATIONAL_INSTITUTION', 'Educational Institution'),
('JOB_DETAIL', 'Job Detail'),
('MACHINE', 'Machine'),
('REQUIRED_MANPOWER', 'Required Manpower'),
('WORK_CAPACITY', 'Work Capacity'),
('WORK_GRADE', 'Work Grade'),
('ATTENDANCE_REWARD', 'Attendance Reward'),
('BENEFITS_NORM', 'Benefits Norm'),
('BONUS_MASTER', 'Bonus Master'),
('FOOD_DEDUCTION', 'Food Deduction'),
('RATE_MULTIPLIER', 'Rate Multiplier'),
('SALARY_CATEGORY', 'Salary Category'),
('TRAVEL_DEDUCTION', 'Travel Deduction'),
('SALARY_VARIABLE', 'Salary Variable'),
('DEPARTMENT', 'Department'),
('DIVISION', 'Division'),
('DESIGNATION', 'Designation'),
('BLOOD_GROUP', 'Blood Group'),
('BANK', 'Bank'),
('BANK_BRANCH', 'Bank Branch'),
('ACCOMMODATION', 'Accommodation');

INSERT INTO tmp_perm_pair (entity_code, op_name) VALUES
-- Dashboard
('DASHBOARD', 'VIEW_ALL'), ('DASHBOARD', 'EXPORT'),
('HR_OVERVIEW', 'VIEW_ALL'), ('HR_OVERVIEW', 'EXPORT'),
('PERFORMANCE_DASHBOARD', 'VIEW_ALL'), ('PERFORMANCE_DASHBOARD', 'EXPORT'),
-- Employee
('EMPLOYEE', 'VIEW_ALL'), ('EMPLOYEE', 'VIEW_BRANCHWISE'), ('EMPLOYEE', 'VIEW_DIVISIONWISE'),
('EMPLOYEE', 'VIEW_DEPARTMENTWISE'), ('EMPLOYEE', 'VIEW_OWN'),
('EMPLOYEE', 'CREATE'), ('EMPLOYEE', 'UPDATE'), ('EMPLOYEE', 'UPDATE_OWN'), ('EMPLOYEE', 'DELETE'),
('EMPLOYEE', 'EXPORT'), ('EMPLOYEE', 'UPLOAD'), ('EMPLOYEE', 'IMPORT'), ('EMPLOYEE', 'APPROVE'),
('WORKER_PROMOTION', 'VIEW'), ('WORKER_PROMOTION', 'VIEW_ALL'), ('WORKER_PROMOTION', 'CREATE'),
('WORKER_PROMOTION', 'REVIEW'), ('WORKER_PROMOTION', 'APPROVE'), ('WORKER_PROMOTION', 'EXPORT'),
('GRADE_ASSIGNMENT', 'VIEW_ALL'), ('GRADE_ASSIGNMENT', 'CREATE'), ('GRADE_ASSIGNMENT', 'UPDATE'),
('GRADE_ASSIGNMENT', 'DELETE'), ('GRADE_ASSIGNMENT', 'EXPORT'),
('MACHINE_ASSIGNMENT', 'VIEW_ALL'), ('MACHINE_ASSIGNMENT', 'CREATE'), ('MACHINE_ASSIGNMENT', 'UPDATE'),
('MACHINE_ASSIGNMENT', 'DELETE'), ('MACHINE_ASSIGNMENT', 'EXPORT'),
('EXIT_PROCESS', 'VIEW_ALL'), ('EXIT_PROCESS', 'VIEW_OWN'), ('EXIT_PROCESS', 'APPLY'),
('EXIT_PROCESS', 'APPROVE'), ('EXIT_PROCESS', 'UPDATE'), ('EXIT_PROCESS', 'EXPORT'),
('PERFORMANCE_LOG', 'VIEW_ALL'), ('PERFORMANCE_LOG', 'ADMIN'), ('PERFORMANCE_LOG', 'CREATE'),
('PERFORMANCE_LOG', 'UPDATE'), ('PERFORMANCE_LOG', 'DELETE'), ('PERFORMANCE_LOG', 'EXPORT'),
('HELPER', 'VIEW_ALL'), ('HELPER', 'CREATE'), ('HELPER', 'UPDATE'), ('HELPER', 'DELETE'),
-- Attendance
('ATTENDANCE', 'VIEW_ALL'), ('ATTENDANCE', 'VIEW_OWN'), ('ATTENDANCE', 'ADMIN'),
('ATTENDANCE', 'EXPORT'), ('ATTENDANCE', 'IMPORT'),
('ATTENDANCE_REGISTER', 'VIEW_ALL'), ('ATTENDANCE_REGISTER', 'EXPORT'),
('MONTHLY_SUMMARY', 'VIEW_ALL'), ('MONTHLY_SUMMARY', 'EXPORT'),
('UNREGISTERED_PUNCH', 'VIEW_ALL'), ('UNREGISTERED_PUNCH', 'UPDATE'), ('UNREGISTERED_PUNCH', 'EXPORT'),
('MANUAL_PUNCH', 'VIEW'), ('MANUAL_PUNCH', 'CREATE'), ('MANUAL_PUNCH', 'APPROVE'),
('MANUAL_PUNCH', 'EXPORT'), ('MANUAL_PUNCH', 'UPLOAD'),
('ATTENDANCE_DEVICE', 'VIEW'), ('ATTENDANCE_DEVICE', 'CREATE'),
('ATTENDANCE_DEVICE', 'UPDATE'), ('ATTENDANCE_DEVICE', 'DELETE'),
-- Leave
('LEAVE', 'APPLY'), ('LEAVE', 'APPROVE'), ('LEAVE', 'VIEW_ALL'), ('LEAVE', 'VIEW_OWN'),
('LEAVE', 'DELETE'), ('LEAVE', 'EXPORT'),
('LEAVE_TYPE', 'VIEW_ALL'), ('LEAVE_TYPE', 'CREATE'), ('LEAVE_TYPE', 'UPDATE'), ('LEAVE_TYPE', 'DELETE'),
('HOLIDAY', 'VIEW_ALL'), ('HOLIDAY', 'CREATE'), ('HOLIDAY', 'UPDATE'), ('HOLIDAY', 'DELETE'),
('HOLIDAY', 'EXPORT'), ('HOLIDAY', 'IMPORT'),
('EARNED_LEAVE', 'VIEW_ALL'), ('EARNED_LEAVE', 'UPDATE'), ('EARNED_LEAVE', 'EXPORT'),
('LEAVE_BALANCE', 'VIEW_ALL'), ('LEAVE_BALANCE', 'VIEW_OWN'), ('LEAVE_BALANCE', 'EXPORT'),
('LEAVE_REPORT', 'VIEW_ALL'), ('LEAVE_REPORT', 'EXPORT'),
-- Overtime
('OVERTIME', 'APPLY'), ('OVERTIME', 'APPROVE'), ('OVERTIME', 'VIEW_ALL'), ('OVERTIME', 'VIEW_OWN'),
('OVERTIME', 'CREATE'), ('OVERTIME', 'UPDATE'), ('OVERTIME', 'DELETE'), ('OVERTIME', 'EXPORT'),
('OVERTIME_PAYMENT', 'VIEW_ALL'), ('OVERTIME_PAYMENT', 'CREATE'),
('OVERTIME_PAYMENT', 'UPDATE'), ('OVERTIME_PAYMENT', 'EXPORT'),
('OVERTIME_REPORT', 'VIEW_ALL'), ('OVERTIME_REPORT', 'EXPORT'),
-- On-duty / Permission
('ON_DUTY', 'APPLY'), ('ON_DUTY', 'APPROVE'), ('ON_DUTY', 'VIEW_ALL'), ('ON_DUTY', 'VIEW_OWN'),
('ON_DUTY', 'EXPORT'),
('PERMISSION_SETTINGS', 'VIEW_ALL'), ('PERMISSION_SETTINGS', 'CREATE'),
('PERMISSION_SETTINGS', 'UPDATE'), ('PERMISSION_SETTINGS', 'DELETE'),
-- Shift
('SHIFT', 'VIEW_ALL'), ('SHIFT', 'CREATE'), ('SHIFT', 'UPDATE'), ('SHIFT', 'DELETE'),
('SHIFT', 'ADMIN'), ('SHIFT', 'ASSIGN'), ('SHIFT', 'EXPORT'), ('SHIFT', 'IMPORT'),
('SHIFT_ROSTER', 'VIEW_ALL'), ('SHIFT_ROSTER', 'CREATE'), ('SHIFT_ROSTER', 'UPDATE'),
('SHIFT_ROSTER', 'DELETE'), ('SHIFT_ROSTER', 'EXPORT'), ('SHIFT_ROSTER', 'UPLOAD'), ('SHIFT_ROSTER', 'IMPORT'),
-- Salary
('SALARY', 'VIEW_ALL'),
('SALARY_ASSIGNMENT', 'VIEW_ALL'), ('SALARY_ASSIGNMENT', 'VIEW_OWN'), ('SALARY_ASSIGNMENT', 'CREATE'),
('SALARY_ASSIGNMENT', 'UPDATE'), ('SALARY_ASSIGNMENT', 'DELETE'), ('SALARY_ASSIGNMENT', 'APPROVE'),
('SALARY_ASSIGNMENT', 'EXPORT'), ('SALARY_ASSIGNMENT', 'UPLOAD'), ('SALARY_ASSIGNMENT', 'IMPORT'),
('SALARY_INCREMENT', 'VIEW_ALL'), ('SALARY_INCREMENT', 'CREATE'), ('SALARY_INCREMENT', 'APPROVE'),
('SALARY_INCREMENT', 'EXPORT'), ('SALARY_INCREMENT', 'IMPORT'),
('PAYROLL_RUN', 'VIEW_ALL'), ('PAYROLL_RUN', 'CREATE'), ('PAYROLL_RUN', 'UPDATE'), ('PAYROLL_RUN', 'EXPORT'),
('PAYSLIP', 'VIEW_ALL'), ('PAYSLIP', 'VIEW_OWN'), ('PAYSLIP', 'EXPORT'), ('PAYSLIP', 'UPLOAD'),
('BONUS', 'VIEW_ALL'), ('BONUS', 'CREATE'), ('BONUS', 'UPDATE'), ('BONUS', 'DELETE'), ('BONUS', 'EXPORT'),
('LOAN', 'VIEW_ALL'), ('LOAN', 'VIEW_OWN'), ('LOAN', 'CREATE'), ('LOAN', 'UPDATE'),
('LOAN', 'DELETE'), ('LOAN', 'EXPORT'),
('ALLOWANCE_DEDUCTION', 'VIEW_ALL'), ('ALLOWANCE_DEDUCTION', 'CREATE'), ('ALLOWANCE_DEDUCTION', 'UPDATE'),
('ALLOWANCE_DEDUCTION', 'DELETE'), ('ALLOWANCE_DEDUCTION', 'EXPORT'),
('IT_DECLARATION', 'VIEW_ALL'), ('IT_DECLARATION', 'VIEW_OWN'), ('IT_DECLARATION', 'CREATE'),
('IT_DECLARATION', 'APPROVE'), ('IT_DECLARATION', 'EXPORT'),
('POI', 'VIEW_ALL'), ('POI', 'UPLOAD'),
('PAYMENT_DISTRIBUTION', 'VIEW_ALL'), ('PAYMENT_DISTRIBUTION', 'CREATE'), ('PAYMENT_DISTRIBUTION', 'EXPORT'),
('SALARY_CALCULATION_SETTINGS', 'VIEW_ALL'), ('SALARY_CALCULATION_SETTINGS', 'CREATE'),
('SALARY_CALCULATION_SETTINGS', 'UPDATE'), ('SALARY_CALCULATION_SETTINGS', 'DELETE'),
('SALARY_ABSTRACT', 'VIEW_ALL'), ('SALARY_ABSTRACT', 'EXPORT'),
('SALARY_AUDIT', 'VIEW_ALL'), ('SALARY_AUDIT', 'EXPORT'),
-- Reports
('REPORT_ABSENTEEISM', 'VIEW_ALL'), ('REPORT_ABSENTEEISM', 'EXPORT'),
('REPORT_ALLOWANCE_DEDUCTION', 'VIEW_ALL'), ('REPORT_ALLOWANCE_DEDUCTION', 'EXPORT'),
('REPORT_AUTOMATIC', 'VIEW_ALL'), ('REPORT_AUTOMATIC', 'EXPORT'),
('REPORT_CURRENT_SALARY', 'VIEW_ALL'), ('REPORT_CURRENT_SALARY', 'EXPORT'),
('REPORT_MANUAL_ATTENDANCE', 'VIEW_ALL'), ('REPORT_MANUAL_ATTENDANCE', 'EXPORT'),
('REPORT_WORK_VALIDATION', 'VIEW_ALL'), ('REPORT_WORK_VALIDATION', 'EXPORT'),
-- Payroll Settings pages: standard CRUD each
('BRANCH', 'VIEW_ALL'), ('BRANCH', 'CREATE'), ('BRANCH', 'UPDATE'), ('BRANCH', 'DELETE'),
('COMPANY', 'VIEW_ALL'), ('COMPANY', 'CREATE'), ('COMPANY', 'UPDATE'), ('COMPANY', 'DELETE'),
('COMPANY_BANK_ACCOUNT', 'VIEW_ALL'), ('COMPANY_BANK_ACCOUNT', 'CREATE'), ('COMPANY_BANK_ACCOUNT', 'UPDATE'), ('COMPANY_BANK_ACCOUNT', 'DELETE'),
('ORGANIZATION', 'VIEW_ALL'), ('ORGANIZATION', 'CREATE'), ('ORGANIZATION', 'UPDATE'), ('ORGANIZATION', 'DELETE'),
('KYC_CATEGORY', 'VIEW_ALL'), ('KYC_CATEGORY', 'CREATE'), ('KYC_CATEGORY', 'UPDATE'), ('KYC_CATEGORY', 'DELETE'),
('LANGUAGE', 'VIEW_ALL'), ('LANGUAGE', 'CREATE'), ('LANGUAGE', 'UPDATE'), ('LANGUAGE', 'DELETE'),
('COUNTRY', 'VIEW_ALL'), ('COUNTRY', 'CREATE'), ('COUNTRY', 'UPDATE'), ('COUNTRY', 'DELETE'),
('STATE', 'VIEW_ALL'), ('STATE', 'CREATE'), ('STATE', 'UPDATE'), ('STATE', 'DELETE'),
('DISTRICT', 'VIEW_ALL'), ('DISTRICT', 'CREATE'), ('DISTRICT', 'UPDATE'), ('DISTRICT', 'DELETE'),
('NATIONALITY', 'VIEW_ALL'), ('NATIONALITY', 'CREATE'), ('NATIONALITY', 'UPDATE'), ('NATIONALITY', 'DELETE'),
('PREVIOUS_EMPLOYER', 'VIEW_ALL'), ('PREVIOUS_EMPLOYER', 'CREATE'), ('PREVIOUS_EMPLOYER', 'UPDATE'), ('PREVIOUS_EMPLOYER', 'DELETE'),
('RECOMMENDATION', 'VIEW_ALL'), ('RECOMMENDATION', 'CREATE'), ('RECOMMENDATION', 'UPDATE'), ('RECOMMENDATION', 'DELETE'),
('RELIGION', 'VIEW_ALL'), ('RELIGION', 'CREATE'), ('RELIGION', 'UPDATE'), ('RELIGION', 'DELETE'),
('SKILL', 'VIEW_ALL'), ('SKILL', 'CREATE'), ('SKILL', 'UPDATE'), ('SKILL', 'DELETE'),
('UNIVERSITY', 'VIEW_ALL'), ('UNIVERSITY', 'CREATE'), ('UNIVERSITY', 'UPDATE'), ('UNIVERSITY', 'DELETE'),
('EDUCATIONAL_INSTITUTION', 'VIEW_ALL'), ('EDUCATIONAL_INSTITUTION', 'CREATE'), ('EDUCATIONAL_INSTITUTION', 'UPDATE'), ('EDUCATIONAL_INSTITUTION', 'DELETE'),
('JOB_DETAIL', 'VIEW_ALL'), ('JOB_DETAIL', 'CREATE'), ('JOB_DETAIL', 'UPDATE'), ('JOB_DETAIL', 'DELETE'),
('MACHINE', 'VIEW_ALL'), ('MACHINE', 'CREATE'), ('MACHINE', 'UPDATE'), ('MACHINE', 'DELETE'),
('REQUIRED_MANPOWER', 'VIEW_ALL'), ('REQUIRED_MANPOWER', 'CREATE'), ('REQUIRED_MANPOWER', 'UPDATE'), ('REQUIRED_MANPOWER', 'DELETE'),
('WORK_CAPACITY', 'VIEW_ALL'), ('WORK_CAPACITY', 'CREATE'), ('WORK_CAPACITY', 'UPDATE'), ('WORK_CAPACITY', 'DELETE'),
('WORK_GRADE', 'VIEW_ALL'), ('WORK_GRADE', 'CREATE'), ('WORK_GRADE', 'UPDATE'), ('WORK_GRADE', 'DELETE'),
('ATTENDANCE_REWARD', 'VIEW_ALL'), ('ATTENDANCE_REWARD', 'CREATE'), ('ATTENDANCE_REWARD', 'UPDATE'), ('ATTENDANCE_REWARD', 'DELETE'),
('BENEFITS_NORM', 'VIEW_ALL'), ('BENEFITS_NORM', 'CREATE'), ('BENEFITS_NORM', 'UPDATE'), ('BENEFITS_NORM', 'DELETE'),
('BONUS_MASTER', 'VIEW_ALL'), ('BONUS_MASTER', 'CREATE'), ('BONUS_MASTER', 'UPDATE'), ('BONUS_MASTER', 'DELETE'),
('FOOD_DEDUCTION', 'VIEW_ALL'), ('FOOD_DEDUCTION', 'CREATE'), ('FOOD_DEDUCTION', 'UPDATE'), ('FOOD_DEDUCTION', 'DELETE'),
('RATE_MULTIPLIER', 'VIEW_ALL'), ('RATE_MULTIPLIER', 'CREATE'), ('RATE_MULTIPLIER', 'UPDATE'), ('RATE_MULTIPLIER', 'DELETE'),
('SALARY_CATEGORY', 'VIEW_ALL'), ('SALARY_CATEGORY', 'CREATE'), ('SALARY_CATEGORY', 'UPDATE'), ('SALARY_CATEGORY', 'DELETE'),
('TRAVEL_DEDUCTION', 'VIEW_ALL'), ('TRAVEL_DEDUCTION', 'CREATE'), ('TRAVEL_DEDUCTION', 'UPDATE'), ('TRAVEL_DEDUCTION', 'DELETE'),
('SALARY_VARIABLE', 'VIEW_ALL'), ('SALARY_VARIABLE', 'CREATE'), ('SALARY_VARIABLE', 'UPDATE'), ('SALARY_VARIABLE', 'DELETE'),
('DEPARTMENT', 'VIEW_ALL'), ('DEPARTMENT', 'CREATE'), ('DEPARTMENT', 'UPDATE'), ('DEPARTMENT', 'DELETE'),
('DIVISION', 'VIEW_ALL'), ('DIVISION', 'CREATE'), ('DIVISION', 'UPDATE'), ('DIVISION', 'DELETE'),
('DESIGNATION', 'VIEW_ALL'), ('DESIGNATION', 'CREATE'), ('DESIGNATION', 'UPDATE'), ('DESIGNATION', 'DELETE'),
('BLOOD_GROUP', 'VIEW_ALL'), ('BLOOD_GROUP', 'CREATE'), ('BLOOD_GROUP', 'UPDATE'), ('BLOOD_GROUP', 'DELETE'),
('BANK', 'VIEW_ALL'), ('BANK', 'CREATE'), ('BANK', 'UPDATE'), ('BANK', 'DELETE'),
('BANK_BRANCH', 'VIEW_ALL'), ('BANK_BRANCH', 'CREATE'), ('BANK_BRANCH', 'UPDATE'), ('BANK_BRANCH', 'DELETE'),
('ACCOMMODATION', 'VIEW_ALL'), ('ACCOMMODATION', 'CREATE'), ('ACCOMMODATION', 'UPDATE'), ('ACCOMMODATION', 'DELETE'),
-- Recruitment (entities already seeded by V2_023): extend with EXPORT / UPLOAD
('JOB_POSTING', 'EXPORT'),
('APPLICATION', 'EXPORT'), ('APPLICATION', 'UPLOAD'),
('INTERVIEW', 'EXPORT'),
('JOB_OFFER', 'EXPORT'), ('JOB_OFFER', 'UPLOAD');

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 0b: Resync SERIAL sequences before the inserts below.
-- Seed/restore paths have inserted rows into these auth_* tables with explicit ids,
-- leaving each owned sequence behind MAX(id). On such a database the next nextval()
-- collides with an existing primary key -- this migration aborted on
-- auth_operation_pkey (id=22 already exists), rolling back the whole script.
-- setval() to the current MAX is idempotent and a no-op on a healthy sequence.
-- Mirrors the auth_permission resync in V2_089 / V2_102 / V2_113.
-- ─────────────────────────────────────────────────────────────────────────────
SELECT setval(
    pg_get_serial_sequence('auth_operation', 'auth_operation_id'),
    GREATEST(COALESCE((SELECT MAX(auth_operation_id) FROM auth_operation), 0), 1),
    true);
SELECT setval(
    pg_get_serial_sequence('auth_entity', 'entity_id'),
    GREATEST(COALESCE((SELECT MAX(entity_id) FROM auth_entity), 0), 1),
    true);
SELECT setval(
    pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1),
    true);
SELECT setval(
    pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1),
    true);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 1: Operations (no unique constraint on name -> WHERE NOT EXISTS)
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT t.op_name, true
FROM tmp_perm_operation t
WHERE NOT EXISTS (
    SELECT 1 FROM auth_operation o WHERE o.auth_operation_name = t.op_name
);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 2: Entities (entity_code is unique; reuse existing rows where present)
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT t.entity_code, t.entity_name, true, CURRENT_TIMESTAMP
FROM tmp_perm_entity t
WHERE NOT EXISTS (
    SELECT 1 FROM auth_entity e WHERE e.entity_code = t.entity_code
);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 3: Entity-Operation pairs
-- (LATERAL pick of lowest operation id guards against duplicate operation names)
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM tmp_perm_pair p
JOIN auth_entity e ON e.entity_code = p.entity_code
JOIN LATERAL (
    SELECT ao.auth_operation_id
    FROM auth_operation ao
    WHERE ao.auth_operation_name = p.op_name
    ORDER BY ao.auth_operation_id
    LIMIT 1
) o ON true
WHERE NOT EXISTS (
    SELECT 1 FROM auth_entity_operation eo
    WHERE eo.entity_id = e.entity_id
      AND eo.auth_operation_id = o.auth_operation_id
);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 4: Role grants
-- Scope-view ops (VIEW_*WISE) are intentionally NOT granted to any role here;
-- they are assigned per role through the Role Permission matrix UI.
-- ─────────────────────────────────────────────────────────────────────────────

-- 4a. SUPER_ADMIN: every catalog pair except the scope-view ops
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN tmp_perm_pair p ON p.op_name NOT IN ('VIEW_BRANCHWISE', 'VIEW_DIVISIONWISE', 'VIEW_DEPARTMENTWISE')
JOIN auth_entity e ON e.entity_code = p.entity_code
JOIN auth_operation o ON o.auth_operation_name = p.op_name
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'SUPER_ADMIN'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- 4b. HR_ADMIN: same as SUPER_ADMIN (WEBSITE_SETTINGS is not part of this catalog
--     and remains SUPER_ADMIN-only per V1_053)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN tmp_perm_pair p ON p.op_name NOT IN ('VIEW_BRANCHWISE', 'VIEW_DIVISIONWISE', 'VIEW_DEPARTMENTWISE')
JOIN auth_entity e ON e.entity_code = p.entity_code
JOIN auth_operation o ON o.auth_operation_name = p.op_name
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'HR_ADMIN'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- 4c. EMPLOYEE: self-service pairs only
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN (VALUES
    ('EMPLOYEE', 'VIEW_OWN'),
    ('EMPLOYEE', 'UPDATE_OWN'),
    ('ATTENDANCE', 'VIEW_OWN'),
    ('EXIT_PROCESS', 'APPLY'),
    ('EXIT_PROCESS', 'VIEW_OWN'),
    ('LEAVE', 'APPLY'),
    ('LEAVE', 'VIEW_OWN'),
    ('LEAVE_BALANCE', 'VIEW_OWN'),
    ('OVERTIME', 'APPLY'),
    ('OVERTIME', 'VIEW_OWN'),
    ('ON_DUTY', 'APPLY'),
    ('ON_DUTY', 'VIEW_OWN'),
    ('PAYSLIP', 'VIEW_OWN'),
    ('LOAN', 'VIEW_OWN'),
    ('SALARY_ASSIGNMENT', 'VIEW_OWN'),
    ('IT_DECLARATION', 'CREATE'),
    ('IT_DECLARATION', 'VIEW_OWN'),
    ('POI', 'UPLOAD')
) AS p(entity_code, op_name) ON true
JOIN auth_entity e ON e.entity_code = p.entity_code
JOIN auth_operation o ON o.auth_operation_name = p.op_name
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'EMPLOYEE'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- ─────────────────────────────────────────────────────────────────────────────
-- Verification: catalog coverage per entity
-- ─────────────────────────────────────────────────────────────────────────────
SELECT e.entity_code || ':' || o.auth_operation_name AS permission_string
FROM tmp_perm_pair p
JOIN auth_entity e ON e.entity_code = p.entity_code
JOIN auth_operation o ON o.auth_operation_name = p.op_name
ORDER BY e.entity_code, o.auth_operation_name;
