-- Add work_grade_id column if it doesn't already exist
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name  = 'emp_machine_assignment'
          AND column_name = 'work_grade_id'
    ) THEN
        ALTER TABLE emp_machine_assignment ADD COLUMN work_grade_id INTEGER;
    END IF;
END$$;

-- Add the FK constraint only if it doesn't already exist
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints
        WHERE constraint_name = 'fk_ema_work_grade'
          AND table_name      = 'emp_machine_assignment'
    ) THEN
        ALTER TABLE emp_machine_assignment
            ADD CONSTRAINT fk_ema_work_grade
            FOREIGN KEY (work_grade_id) REFERENCES master_work_grade(work_grade_id);
    END IF;
END$$;
