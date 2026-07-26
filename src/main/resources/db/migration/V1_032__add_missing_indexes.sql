-- Add missing indexes for better query performance

-- EmpFitnessDetail: Index on emp_no for employee lookups
CREATE INDEX IF NOT EXISTS idx_fitness_emp_no ON emp_fitness_detail(emp_no);

-- MasterSalaryCategory: Indexes for category lookup and status filtering
CREATE INDEX IF NOT EXISTS idx_salary_cat_name ON master_salary_category(category_name);
CREATE INDEX IF NOT EXISTS idx_salary_cat_status ON master_salary_category(status);

-- MasterSalaryStructure: Indexes for FK lookups (category and variable)
CREATE INDEX IF NOT EXISTS idx_salary_struct_category ON master_salary_structure(salary_category_id);
CREATE INDEX IF NOT EXISTS idx_salary_struct_variable ON master_salary_structure(variable_id);

-- MasterVariable: Indexes for name, type, and status filtering
CREATE INDEX IF NOT EXISTS idx_variable_name ON master_variable(variable_name);
CREATE INDEX IF NOT EXISTS idx_variable_type ON master_variable(type);
CREATE INDEX IF NOT EXISTS idx_variable_status ON master_variable(status);

-- AuthRole: Index on is_active for active role filtering
CREATE INDEX IF NOT EXISTS idx_auth_role_active ON auth_role(is_active);

-- EmpContactDetail: Indexes for address_type and is_primary filtering
CREATE INDEX IF NOT EXISTS idx_contact_address_type ON emp_contact_detail(address_type);
CREATE INDEX IF NOT EXISTS idx_contact_is_primary ON emp_contact_detail(is_primary);

-- Composite indexes for common query patterns

-- EmpContactDetail: Composite for finding primary address by employee
CREATE INDEX IF NOT EXISTS idx_contact_emp_primary ON emp_contact_detail(emp_no, is_primary);

-- EmpContactDetail: Composite for finding address by type for employee
CREATE INDEX IF NOT EXISTS idx_contact_emp_type ON emp_contact_detail(emp_no, address_type);

-- EmpBankDetail: Composite for finding primary account by employee
CREATE INDEX IF NOT EXISTS idx_bank_emp_primary ON emp_bank_detail(emp_no, is_primary);

-- EmpBankDetail: Composite for finding account by type for employee
CREATE INDEX IF NOT EXISTS idx_bank_emp_type ON emp_bank_detail(emp_no, account_type);

-- EmpAttendDailySummary: Composite for date range queries
CREATE INDEX IF NOT EXISTS idx_summary_emp_date_range ON emp_attend_daily_summary(emp_no, attend_date);

-- EmpLeaveReqHeader: Composite for employee status queries
CREATE INDEX IF NOT EXISTS idx_leave_req_emp_status ON emp_leave_req_header(emp_no, status);

-- EmpPermission: Composite for employee date range queries
CREATE INDEX IF NOT EXISTS idx_perm_emp_date ON emp_permission(emp_no, req_date);

-- EmpOvertime: Composite for employee date range queries
CREATE INDEX IF NOT EXISTS idx_ot_emp_date ON emp_overtime(emp_no, overtime_date);

