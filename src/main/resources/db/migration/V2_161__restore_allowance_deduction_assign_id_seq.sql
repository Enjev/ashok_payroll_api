-- Restore emp_allowance_deduction_assign_id_seq on databases that lost it.
--
-- AllowanceDeductionService.generateNextAssignId() calls nextval() on this sequence. Production
-- reported 'relation "emp_allowance_deduction_assign_id_seq" does not exist' 143 times in a week.
-- The sequence is created by V1_100, but a database that was baselined past that script never got
-- it. The Java fallback (MAX(assign_id) + 1) cannot rescue the call: once nextval() fails inside
-- the @Transactional method, PostgreSQL marks the whole transaction aborted and rejects the fallback
-- query too, so the assignment fails.
--
-- Idempotent: CREATE ... IF NOT EXISTS, and setval() only ever moves the sequence up to MAX, so it
-- is a no-op on a healthy database.
CREATE SEQUENCE IF NOT EXISTS emp_allowance_deduction_assign_id_seq;

SELECT setval(
    'emp_allowance_deduction_assign_id_seq',
    GREATEST(
        COALESCE((SELECT MAX(assign_id) FROM emp_allowance_deduction), 0),
        (SELECT last_value FROM emp_allowance_deduction_assign_id_seq),
        1),
    -- is_called: true once any id has been issued, so the next nextval() is MAX + 1.
    (SELECT COALESCE(MAX(assign_id), 0) > 0 FROM emp_allowance_deduction)
        OR (SELECT is_called FROM emp_allowance_deduction_assign_id_seq));
