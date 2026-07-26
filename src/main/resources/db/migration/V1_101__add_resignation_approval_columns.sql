-- Add resignation approval workflow columns to emp_exit_detail table
ALTER TABLE emp_exit_detail
ADD COLUMN IF NOT EXISTS approver_emp_no VARCHAR(10),
ADD COLUMN IF NOT EXISTS approver_remarks TEXT,
ADD COLUMN IF NOT EXISTS approval_date DATE;

-- Add foreign key constraint for approver
ALTER TABLE emp_exit_detail
ADD CONSTRAINT fk_approver_emp_no 
FOREIGN KEY (approver_emp_no) REFERENCES emp_master(emp_no) ON DELETE SET NULL;

-- Create index for approval queries
CREATE INDEX IF NOT EXISTS idx_emp_exit_status ON emp_exit_detail(status);
CREATE INDEX IF NOT EXISTS idx_emp_exit_approver ON emp_exit_detail(approver_emp_no);

-- Update existing records to set INITIATED status to PENDING_APPROVAL
UPDATE emp_exit_detail SET status = 'PENDING_APPROVAL' WHERE status = 'INITIATED';
