-- Records that name an employee as the person who acted cannot name a support account, which has no
-- employee number. These columns hold "<name> (Support)" when support acted, and stay NULL when an
-- employee did. The login name is in sys_change_log.

ALTER TABLE payroll_run
    ADD COLUMN triggered_by_support VARCHAR(200),
    ADD COLUMN approved_by_support  VARCHAR(200),
    ADD COLUMN published_by_support VARCHAR(200),
    ADD COLUMN reverted_by_support  VARCHAR(200);

-- A run still always has a creator: an employee or a support person.
ALTER TABLE payroll_run ALTER COLUMN triggered_by DROP NOT NULL;
ALTER TABLE payroll_run ADD CONSTRAINT chk_payroll_run_creator
    CHECK (triggered_by IS NOT NULL OR triggered_by_support IS NOT NULL);

ALTER TABLE emp_leave_request     ADD COLUMN decided_by_support   VARCHAR(200);
ALTER TABLE emp_overtime          ADD COLUMN decided_by_support   VARCHAR(200);
ALTER TABLE emp_permission        ADD COLUMN decided_by_support   VARCHAR(200);
ALTER TABLE emp_exit_detail       ADD COLUMN decided_by_support   VARCHAR(200);
ALTER TABLE salary_assignment     ADD COLUMN approved_by_support  VARCHAR(200);
ALTER TABLE salary_assignment_aud ADD COLUMN approved_by_support  VARCHAR(200);
ALTER TABLE sys_job_run           ADD COLUMN triggered_by_support VARCHAR(200);
