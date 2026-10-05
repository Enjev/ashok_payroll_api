-- A task member's stint can run past midnight, so the leave time is then earlier on the clock than the
-- join time. V2_154 first shipped a joined_at < left_at check that rejects exactly that; databases that
-- ran that version still have it. Idempotent: a no-op where V2_154 no longer creates it.
ALTER TABLE emp_task_assignment_members DROP CONSTRAINT IF EXISTS chk_task_assign_mem_times;
