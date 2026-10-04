-- V2_145 — Multi-level approval chain for employee promotions.
--
-- The promotion is created by a Supervisor (that creation is Level 1). It must then be approved
-- in order by the HOD, the GM and the MD. emp_promotion.status stays PENDING while it travels the
-- chain and current_stage says who is next (HOD -> GM -> MD, NULL once finished). After the MD
-- approves, status becomes APPROVED and the daily PROMOTION_APPLY job applies it on its date.
--
-- emp_promotion_approval is the trail: one row per decision (and one SUBMITTED row for Level 1).
-- Idempotent.

ALTER TABLE emp_promotion ADD COLUMN IF NOT EXISTS current_stage VARCHAR(10);
ALTER TABLE emp_promotion ADD COLUMN IF NOT EXISTS submitted_by VARCHAR(100);
ALTER TABLE emp_promotion_aud ADD COLUMN IF NOT EXISTS current_stage VARCHAR(10);
ALTER TABLE emp_promotion_aud ADD COLUMN IF NOT EXISTS submitted_by VARCHAR(100);

-- Promotions already waiting (saved by the first version of the approval screen, one-step approval)
-- enter the chain at the HOD stage; their creator is the audit user.
UPDATE emp_promotion
SET current_stage = 'HOD',
    submitted_by = COALESCE(submitted_by, created_by)
WHERE status = 'PENDING' AND current_stage IS NULL;

CREATE TABLE IF NOT EXISTS emp_promotion_approval (
    id            SERIAL PRIMARY KEY,
    promotion_id  INTEGER      NOT NULL REFERENCES emp_promotion (id),
    stage         VARCHAR(20)  NOT NULL,            -- SUPERVISOR (creation), HOD, GM, MD
    decision      VARCHAR(20)  NOT NULL,            -- SUBMITTED, APPROVED, REJECTED
    decided_by    VARCHAR(100) NOT NULL,            -- emp_no of the person
    decided_at    TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    remarks       VARCHAR(500)
);

CREATE INDEX IF NOT EXISTS idx_emp_promotion_approval_promotion
    ON emp_promotion_approval (promotion_id, id);

-- One decision per stage per promotion (SUBMITTED uses stage SUPERVISOR).
CREATE UNIQUE INDEX IF NOT EXISTS uq_emp_promotion_approval_stage
    ON emp_promotion_approval (promotion_id, stage);

CREATE INDEX IF NOT EXISTS idx_emp_promotion_stage
    ON emp_promotion (current_stage) WHERE status = 'PENDING';
