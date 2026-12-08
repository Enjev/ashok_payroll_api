-- The overtime list is rebuilt from attendance on every load, so a deleted row came straight back.
-- Delete now marks the employee as removed for that month; Sync & Recalculate brings them back.
ALTER TABLE emp_overtime_calculation
    ADD COLUMN is_removed BOOLEAN NOT NULL DEFAULT FALSE;
