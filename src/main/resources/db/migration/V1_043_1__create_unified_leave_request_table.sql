-- Migration: Create Unified Leave Request Table
-- This follows the market-standard single-table approach for leave management
-- Used by popular HRMS systems like BambooHR, Workday, Zoho People, greytHR

-- Create the new unified leave request table
CREATE TABLE emp_leave_request (
    leave_request_id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    leave_type_id INTEGER NOT NULL REFERENCES master_leave_type(leave_type_id),
    
    -- Date range for leave
    from_date DATE NOT NULL,
    to_date DATE NOT NULL,
    
    -- Day portions for half-day support
    from_day_portion VARCHAR(20) DEFAULT 'FULL' NOT NULL 
        CHECK (from_day_portion IN ('FULL', 'FIRST_HALF', 'SECOND_HALF')),
    to_day_portion VARCHAR(20) DEFAULT 'FULL' NOT NULL 
        CHECK (to_day_portion IN ('FULL', 'FIRST_HALF', 'SECOND_HALF')),
    
    -- Calculated/stored number of days
    number_of_days DECIMAL(5,1) NOT NULL,
    
    -- Leave details
    reason TEXT,
    
    -- Approval workflow
    approver_emp_no VARCHAR(20) REFERENCES emp_master(emp_no),
    approved_at TIMESTAMP,
    status VARCHAR(20) DEFAULT 'PENDING' NOT NULL 
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    approver_comments TEXT,
    
    -- Alternate contact during leave
    alternate_contact_name VARCHAR(100),
    
    -- Document attachment (for medical certificates, etc.)
    attachment_path VARCHAR(500),
    
    -- Audit fields
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    
    -- Constraints
    CONSTRAINT chk_leave_date_range CHECK (from_date <= to_date),
    CONSTRAINT chk_number_of_days_positive CHECK (number_of_days > 0)
);

-- Create indexes for common query patterns
CREATE INDEX IF NOT EXISTS idx_leave_req_emp_unified ON emp_leave_request(emp_no);
CREATE INDEX IF NOT EXISTS idx_leave_req_approver_unified ON emp_leave_request(approver_emp_no);
CREATE INDEX IF NOT EXISTS idx_leave_req_status_unified ON emp_leave_request(status);
CREATE INDEX IF NOT EXISTS idx_leave_req_dates_unified ON emp_leave_request(from_date, to_date);
CREATE INDEX IF NOT EXISTS idx_leave_req_type_unified ON emp_leave_request(leave_type_id);
CREATE INDEX IF NOT EXISTS idx_leave_req_created_unified ON emp_leave_request(created_date_time DESC);

-- Composite index for common filtering scenarios
CREATE INDEX IF NOT EXISTS idx_leave_req_emp_status_unified ON emp_leave_request(emp_no, status);
CREATE INDEX idx_leave_req_emp_dates ON emp_leave_request(emp_no, from_date, to_date);

-- Add comments for documentation
COMMENT ON TABLE emp_leave_request IS 'Unified leave request table following market-standard single-table approach';
COMMENT ON COLUMN emp_leave_request.from_day_portion IS 'Day portion for start date: FULL, FIRST_HALF (morning), SECOND_HALF (afternoon)';
COMMENT ON COLUMN emp_leave_request.to_day_portion IS 'Day portion for end date: FULL, FIRST_HALF, SECOND_HALF';
COMMENT ON COLUMN emp_leave_request.number_of_days IS 'Total leave days including half-day calculations';

-- Migrate existing data from header/detail tables to new unified table
-- This handles the case where an employee might have applied for different leave types
-- in a single request (old model) - we create separate requests for each leave type
INSERT INTO emp_leave_request (
    emp_no,
    leave_type_id,
    from_date,
    to_date,
    from_day_portion,
    to_day_portion,
    number_of_days,
    reason,
    approver_emp_no,
    approved_at,
    status,
    approver_comments,
    alternate_contact_name,
    is_comp_off,
    created_by,
    created_date_time,
    updated_by,
    updated_date_time
)
SELECT 
    h.emp_no,
    d.leave_type_id,
    MIN(d.leave_date) as from_date,
    MAX(d.leave_date) as to_date,
    -- For single day, use the day_portion; for multi-day, default to FULL
    CASE 
        WHEN MIN(d.leave_date) = MAX(d.leave_date) THEN MAX(d.day_portion)
        ELSE 'FULL'
    END as from_day_portion,
    CASE 
        WHEN MIN(d.leave_date) = MAX(d.leave_date) THEN MAX(d.day_portion)
        ELSE 'FULL'
    END as to_day_portion,
    -- Calculate number of days
    SUM(CASE WHEN d.day_portion = 'FULL' THEN 1.0 ELSE 0.5 END) as number_of_days,
    h.comments as reason,
    h.approver_emp_no,
    h.approved_at,
    h.status,
    h.comments as approver_comments,
    h.alternate_emp_name,
    h.created_by,
    h.created_date_time,
    h.updated_by,
    h.updated_date_time
FROM emp_leave_req_header h
JOIN emp_leave_req_detail d ON h.header_id = d.header_id
GROUP BY 
    h.header_id,
    h.emp_no,
    d.leave_type_id,
    h.comments,
    h.approver_emp_no,
    h.approved_at,
    h.status,
    h.alternate_emp_name,
    h.created_by,
    h.created_date_time,
    h.updated_by,
    h.updated_date_time;

-- Note: The old tables (emp_leave_req_header, emp_leave_req_detail) are kept for now
-- They can be dropped in a future migration after verifying data integrity
-- DROP TABLE IF EXISTS emp_leave_req_detail;
-- DROP TABLE IF EXISTS emp_leave_req_header;

