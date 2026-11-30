-- An employee must have exactly one primary bank account. Older saves trusted whatever flags the
-- form sent, so some employees ended up with several. Keep one (prefer Operative, then the most
-- recently updated, then the lowest id) and clear the flag on the rest. No rows are deleted.
WITH ranked AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY emp_no
               ORDER BY (status = 'In-operative'), updated_date_time DESC NULLS LAST, id
           ) AS rn
    FROM emp_bank_detail
    WHERE is_primary = TRUE
)
UPDATE emp_bank_detail b
SET is_primary = FALSE
FROM ranked r
WHERE b.id = r.id AND r.rn > 1;
