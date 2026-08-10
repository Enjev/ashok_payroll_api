-- =============================================================
-- V2_028 ?" Add composite indexes for attendance performance
-- Improves queries in Daily Processing and Punch Recording
-- =============================================================

-- EmpShiftRoster is heavily queried by resolvePunchDate and updateDailySummary
CREATE INDEX IF NOT EXISTS idx_roster_emp_dates ON emp_shift_roster (emp_no, effective_from, effective_to);

-- EmpLeaveRequest is checked on every punch
CREATE INDEX IF NOT EXISTS idx_leave_emp_dates_status ON emp_leave_request (emp_no, from_date, to_date, status);

-- EmpPermission is checked on every punch
CREATE INDEX IF NOT EXISTS idx_perm_emp_date_status ON emp_permission (emp_no, req_date, status);

-- MasterHoliday is checked on every punch
CREATE INDEX IF NOT EXISTS idx_holiday_branch_date ON master_holiday (branch_id, holiday_date);
