-- V2_083__create_emp_attend_unregistered_punch_table.sql
-- Staging table for raw biometric punches from unregistered / unenrolled employees.
-- Allows punches to be safely collected without rejection, and retroactively matched when the employee is registered.

CREATE TABLE emp_attend_unregistered_punch (
    id BIGSERIAL PRIMARY KEY,
    employee_code VARCHAR(50) NOT NULL,
    device_serial VARCHAR(100) NOT NULL DEFAULT 'UNKNOWN',
    device_id VARCHAR(100),
    punch_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    punch_direction VARCHAR(10) NOT NULL,
    punch_type VARCHAR(20),
    punch_source VARCHAR(20) DEFAULT 'ESSL_UNREGISTERED',
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    resolved_emp_no VARCHAR(10) REFERENCES emp_master(emp_no),
    resolved_at TIMESTAMP WITHOUT TIME ZONE,
    resolved_by VARCHAR(100),
    notes VARCHAR(255),
    created_at TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITHOUT TIME ZONE
);

CREATE INDEX idx_unreg_punch_code ON emp_attend_unregistered_punch(employee_code);
CREATE INDEX idx_unreg_punch_time ON emp_attend_unregistered_punch(punch_time);
CREATE INDEX idx_unreg_punch_status ON emp_attend_unregistered_punch(status);
CREATE UNIQUE INDEX uq_unreg_punch_event ON emp_attend_unregistered_punch(employee_code, device_serial, punch_time);

COMMENT ON TABLE emp_attend_unregistered_punch IS 'Staging table for raw punches belonging to unenrolled or unregistered employees';
COMMENT ON COLUMN emp_attend_unregistered_punch.status IS 'Status of the punch: PENDING (awaiting employee registration), RESOLVED (matched and processed), IGNORED (dismissed)';
