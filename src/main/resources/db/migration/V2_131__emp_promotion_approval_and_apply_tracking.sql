-- V2_131 — Approval + apply tracking for employee promotions.
--
-- A promotion with a future effective date is saved PENDING. It must be APPROVED (or REJECTED)
-- by an authorised user, and the daily PROMOTION_APPLY job then applies APPROVED promotions whose
-- effective date has arrived and marks them APPLIED (who/when recorded). Immediate promotions are
-- applied at save time and are stored directly as APPLIED.
--
-- new_reporting_managers keeps the requested managers (comma-separated emp_no, in priority order)
-- so a future-dated promotion can apply them later, exactly as an immediate one does.

ALTER TABLE emp_promotion ADD COLUMN IF NOT EXISTS new_reporting_managers VARCHAR(500);
ALTER TABLE emp_promotion ADD COLUMN IF NOT EXISTS decided_by VARCHAR(100);
ALTER TABLE emp_promotion ADD COLUMN IF NOT EXISTS decided_at TIMESTAMP WITHOUT TIME ZONE;
ALTER TABLE emp_promotion ADD COLUMN IF NOT EXISTS decision_remarks VARCHAR(500);
ALTER TABLE emp_promotion ADD COLUMN IF NOT EXISTS applied_by VARCHAR(100);
ALTER TABLE emp_promotion ADD COLUMN IF NOT EXISTS applied_at TIMESTAMP WITHOUT TIME ZONE;

ALTER TABLE emp_promotion_aud ADD COLUMN IF NOT EXISTS new_reporting_managers VARCHAR(500);
ALTER TABLE emp_promotion_aud ADD COLUMN IF NOT EXISTS decided_by VARCHAR(100);
ALTER TABLE emp_promotion_aud ADD COLUMN IF NOT EXISTS decided_at TIMESTAMP WITHOUT TIME ZONE;
ALTER TABLE emp_promotion_aud ADD COLUMN IF NOT EXISTS decision_remarks VARCHAR(500);
ALTER TABLE emp_promotion_aud ADD COLUMN IF NOT EXISTS applied_by VARCHAR(100);
ALTER TABLE emp_promotion_aud ADD COLUMN IF NOT EXISTS applied_at TIMESTAMP WITHOUT TIME ZONE;

-- Before this migration APPROVED meant "approved and already applied at save time" (nothing ever
-- read PENDING rows). Re-label those so the apply job can never pick them up a second time.
UPDATE emp_promotion
SET status = 'APPLIED',
    applied_at = COALESCE(applied_at, effective_date::timestamp)
WHERE status = 'APPROVED' AND applied_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_emp_promotion_due
    ON emp_promotion (effective_date) WHERE status = 'APPROVED';
