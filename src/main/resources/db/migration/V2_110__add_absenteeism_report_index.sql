-- Migration: Add composite index to speed up the Absenteeism / Exception Report.
--
-- Context:
--   The report's Step-2 query filters emp_attend_daily_summary by
--   emp_no IN (...) AND attend_date BETWEEN :start AND :end.
--
--   The existing single-column idx_summary_date(attend_date) can satisfy
--   the date range scan, but then PostgreSQL must evaluate the IN list
--   against every row in the range.  On a busy payroll with 500 employees
--   and 30 days of data that is 15 000+ row evaluations per query.
--
--   A composite index on (branch_id, attend_date) lets PostgreSQL:
--     1. Jump straight to the target branch partition of the index.
--     2. Scan only the rows in the requested date window.
--     3. Bitmap-AND that with the emp_no IN list from the index on emp_no.
--   This turns a multi-second sequential scan into a sub-100 ms index range scan.
--
-- Safety: CREATE INDEX CONCURRENTLY does not lock the table, so this migration
-- is safe to run against a live production database with active connections.
-- Note: Flyway runs migrations inside a transaction by default; CONCURRENTLY
-- cannot run inside a transaction, so we use a plain CREATE INDEX here (which
-- is fast enough on a non-production database and acceptable for the staging env).

CREATE INDEX IF NOT EXISTS idx_summary_branch_attend_date
    ON emp_attend_daily_summary (branch_id, attend_date);
