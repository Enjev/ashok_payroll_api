-- V2_063__machine_assignment_junction_table.sql

-- 1. Create the new junction table for multiple machine assignments
CREATE TABLE IF NOT EXISTS emp_machine_assignment_machines (
    assignment_id BIGINT NOT NULL,
    machine_id INTEGER NOT NULL,
    PRIMARY KEY (assignment_id, machine_id),
    CONSTRAINT fk_emp_machine_assignment_machines_assignment FOREIGN KEY (assignment_id) REFERENCES emp_machine_assignment(id) ON DELETE CASCADE,
    CONSTRAINT fk_emp_machine_assignment_machines_machine FOREIGN KEY (machine_id) REFERENCES master_machine(machine_id)
);

-- 2. Migrate existing data from emp_machine_assignment to the new junction table
INSERT INTO emp_machine_assignment_machines (assignment_id, machine_id)
SELECT id, machine_id
FROM emp_machine_assignment
WHERE machine_id IS NOT NULL
ON CONFLICT (assignment_id, machine_id) DO NOTHING;

-- 3. Drop the old machine_id column and its foreign key
ALTER TABLE emp_machine_assignment DROP CONSTRAINT IF EXISTS fk_emp_machine_assignment_machine;
ALTER TABLE emp_machine_assignment DROP COLUMN IF EXISTS machine_id;
