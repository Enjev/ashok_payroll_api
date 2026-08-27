-- ═══════════════════════════════════════════════════════════════════════════════
--  Salary engine: input provenance, run attempts, and the structured audit trail
-- ═══════════════════════════════════════════════════════════════════════════════
--
--  This migration supports three things the new salary engine needs:
--
--  1. PROVENANCE — every payroll entry stores the inputs it was computed from
--     (day buckets, denominator, factor, statutory bases, which norms applied),
--     so a payslip can explain itself months later without re-deriving anything.
--     Previously an entry stored only outputs, and the numbers on the business
--     team's own spreadsheet could not be persisted at all.
--
--  2. ATTEMPTS + ACTIVE FLAG — a reverted run is DEACTIVATED, never deleted, and
--     the replacement becomes the single active record for the month. Enforced by
--     partial unique indexes so the database itself refuses two active records,
--     rather than trusting application code.
--
--     This also fixes a hard defect: PayrollRunRepository.findByPayMonthAndRunType
--     returns Optional on a non-unique key. After one revert + one rerun there are
--     two rows for the month, and the next createRun throws
--     IncorrectResultSizeDataAccessException -> HTTP 500, permanently. A month
--     could be rerun exactly once.
--
--  3. AUDIT — run transitions move out of the free-text `remarks` column into a
--     queryable table with actor, reason, scope and run totals.
--
--  Also adds HOLIDAY_WORKED support to the monthly attendance summary: holiday
--  working is already DETECTED upstream (the HOLIDAY_PUNCH flag, HR-approved) but
--  consolidation collapsed it into holiday_days, so the 2x entitlement was
--  unimplementable from the data payroll received.
--
--  Every statement is idempotent (IF NOT EXISTS / guarded DO blocks).
--
--  NUMBERING NOTE: this is V2_076, not V2_075. Staging_v2 already has a V2_075
--  ("add machine count to work capacity") applied on 2026-08-25 from another
--  branch that is not merged into deploy/staging. With out-of-order: false, a
--  second V2_075 would be rejected. Always check the live flyway_schema_history
--  before picking a version, not just the files on your branch.
-- ═══════════════════════════════════════════════════════════════════════════════


-- ───────────────────────────────────────────────────────────────────────────────
-- 1. PROVENANCE COLUMNS on payroll_run_entry
-- ───────────────────────────────────────────────────────────────────────────────
-- The day-bucket split the business formula is built on. `working_days`, `paid_days`
-- and `lop_days` already exist but describe the OLD model (working days = calendar
-- minus holidays minus week-offs). These columns describe the new one.

ALTER TABLE payroll_run_entry
    ADD COLUMN IF NOT EXISTS worked_days           NUMERIC(6,2),   -- W  (PRESENT + ON_DUTY, half-day = 0.5)
    ADD COLUMN IF NOT EXISTS week_off_days         NUMERIC(6,2),   -- O  (paid for MONTHLY only)
    ADD COLUMN IF NOT EXISTS holiday_days          NUMERIC(6,2),   -- H  (paid 1x)
    ADD COLUMN IF NOT EXISTS holiday_worked_days   NUMERIC(6,2),   -- H_dw (paid 2x - double wages)
    ADD COLUMN IF NOT EXISTS paid_leave_days       NUMERIC(6,2),   -- L  (EL / CL, paid 1x)
    ADD COLUMN IF NOT EXISTS absent_days           NUMERIC(6,2),   -- A  (derived residual, paid 0x)
    ADD COLUMN IF NOT EXISTS denominator_days      INTEGER,        -- D  (0 for DAILY - no denominator)
    ADD COLUMN IF NOT EXISTS paid_weight           NUMERIC(8,2),   -- P  (a worked holiday counts 2.0)
    ADD COLUMN IF NOT EXISTS proration_factor      NUMERIC(12,6),  -- f  (MAY exceed 1.0 - see below)
    ADD COLUMN IF NOT EXISTS pf_base               NUMERIC(15,2),  -- after the flat cap
    ADD COLUMN IF NOT EXISTS pf_base_uncapped      NUMERIC(15,2),  -- before the flat cap
    ADD COLUMN IF NOT EXISTS esi_base              NUMERIC(15,2),
    ADD COLUMN IF NOT EXISTS esi_base_uncapped     NUMERIC(15,2),
    ADD COLUMN IF NOT EXISTS pf_eps                NUMERIC(12,2),  -- 8.33% employer pension share
    ADD COLUMN IF NOT EXISTS pf_epf                NUMERIC(12,2),  -- 3.67% RESIDUAL (12% - EPS)
    ADD COLUMN IF NOT EXISTS pf_edli               NUMERIC(12,2),  -- company cost, never deducted
    ADD COLUMN IF NOT EXISTS pf_admin              NUMERIC(12,2),  -- company cost, never deducted
    ADD COLUMN IF NOT EXISTS salary_type           VARCHAR(20),    -- MONTHLY | DAILY
    ADD COLUMN IF NOT EXISTS calculation_type      VARCHAR(30),    -- ACTUAL_MONTH_DAYS | FIXED_30_DAYS | FIXED_26_DAYS
    ADD COLUMN IF NOT EXISTS pf_norms_effective_from  DATE,        -- which PF norms row applied
    ADD COLUMN IF NOT EXISTS esi_norms_effective_from DATE,        -- which ESI norms row applied
    ADD COLUMN IF NOT EXISTS computation_notes     TEXT;           -- why a cap bit, why a deduction is zero

-- proration_factor is NUMERIC(12,6) and deliberately NOT constrained to <= 1.
-- A factor above 1.0 is correct when holiday-work premiums outweigh unpaid days:
-- e.g. worked 23 + week-off 5 + holiday 1 + holiday-WORKED 1 + paid leave 1 over a
-- 31-day month gives P = 32, D = 31, f = 1.032258. A CHECK (factor <= 1) here would
-- silently reject exactly the case the business asked us to support.

COMMENT ON COLUMN payroll_run_entry.holiday_worked_days IS
    'Holidays actually worked. Paid at 2x (double wages), and the premium counts towards both the PF and ESI bases.';
COMMENT ON COLUMN payroll_run_entry.absent_days IS
    'DERIVED as calendar_days_in_period - (worked + week_off + holiday + holiday_worked + paid_leave). Never read directly.';
COMMENT ON COLUMN payroll_run_entry.proration_factor IS
    'P/D for MONTHLY, or the paid day count for DAILY. MAY EXCEED 1.0 when holiday-work premiums apply - do not clamp.';
COMMENT ON COLUMN payroll_run_entry.pf_epf IS
    'Employer EPF 3.67%, computed as (12% - EPS 8.33%) so that EPF + EPS always equals the 12% remitted to EPFO.';


-- ───────────────────────────────────────────────────────────────────────────────
-- 2. THE SAME PROVENANCE on emp_payslip
-- ───────────────────────────────────────────────────────────────────────────────
-- A payslip is an immutable snapshot taken at publish. It must be able to explain
-- itself without joining back to a run that may since have been superseded.

ALTER TABLE emp_payslip
    ADD COLUMN IF NOT EXISTS worked_days           NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS week_off_days         NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS holiday_days          NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS holiday_worked_days   NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS paid_leave_days       NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS absent_days           NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS denominator_days      INTEGER,
    ADD COLUMN IF NOT EXISTS paid_weight           NUMERIC(8,2),
    ADD COLUMN IF NOT EXISTS proration_factor      NUMERIC(12,6),
    ADD COLUMN IF NOT EXISTS pf_base               NUMERIC(15,2),
    ADD COLUMN IF NOT EXISTS esi_base              NUMERIC(15,2),
    ADD COLUMN IF NOT EXISTS pf_eps                NUMERIC(12,2),
    ADD COLUMN IF NOT EXISTS pf_epf                NUMERIC(12,2),
    ADD COLUMN IF NOT EXISTS pf_edli               NUMERIC(12,2),
    ADD COLUMN IF NOT EXISTS pf_admin              NUMERIC(12,2),
    ADD COLUMN IF NOT EXISTS salary_type           VARCHAR(20),
    ADD COLUMN IF NOT EXISTS calculation_type      VARCHAR(30),
    ADD COLUMN IF NOT EXISTS computation_notes     TEXT;


-- ───────────────────────────────────────────────────────────────────────────────
-- 3. ATTEMPT MODEL — attempt_no + is_active
-- ───────────────────────────────────────────────────────────────────────────────

ALTER TABLE payroll_run
    ADD COLUMN IF NOT EXISTS attempt_no  INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS is_active   BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE payroll_run_entry
    ADD COLUMN IF NOT EXISTS is_active   BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE emp_payslip
    ADD COLUMN IF NOT EXISTS is_active   BOOLEAN NOT NULL DEFAULT TRUE;

-- Existing terminal-state runs must not count as active, or the partial unique
-- index below would reject a legitimate new attempt for a month that was reverted
-- before this migration ran.
UPDATE payroll_run
   SET is_active = FALSE
 WHERE status IN ('REVERTED', 'DISCARDED', 'SUPERSEDED', 'FAILED')
   AND is_active = TRUE;

-- Backfill attempt_no for months that already have several rows, oldest = 1.
WITH ranked AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY pay_month, run_type ORDER BY triggered_at, id) AS seq
      FROM payroll_run
)
UPDATE payroll_run p
   SET attempt_no = r.seq
  FROM ranked r
 WHERE p.id = r.id
   AND p.attempt_no <> r.seq;

-- Entries and payslips inherit the active flag from their run.
UPDATE payroll_run_entry e
   SET is_active = FALSE
  FROM payroll_run r
 WHERE e.run_id = r.id
   AND r.is_active = FALSE
   AND e.is_active = TRUE;

UPDATE emp_payslip s
   SET is_active = FALSE
  FROM payroll_run r
 WHERE s.payroll_run_id = r.id
   AND r.is_active = FALSE
   AND s.is_active = TRUE;

COMMENT ON COLUMN payroll_run.attempt_no IS
    'Attempt number for this (pay_month, run_type). A rerun is a new attempt; nothing is ever deleted.';
COMMENT ON COLUMN payroll_run.is_active IS
    'Exactly one active run per (pay_month, run_type), enforced by uq_payroll_run_active_month. Reverting deactivates rather than deletes.';


-- ───────────────────────────────────────────────────────────────────────────────
-- 4. "ONE ACTIVE RECORD PER MONTH" — enforced by the database
-- ───────────────────────────────────────────────────────────────────────────────

-- At most one ACTIVE run per (pay_month, run_type). Reverted/discarded/superseded
-- rows are excluded, so a month can be rerun without limit.
CREATE UNIQUE INDEX IF NOT EXISTS uq_payroll_run_active_month
    ON payroll_run (pay_month, run_type)
 WHERE is_active;

-- The old constraint UNIQUE (emp_no, pay_month) made the attempt model impossible:
-- retaining a reverted run's payslips blocked inserting the replacement's. Replace
-- it with the partial equivalent so history can be kept alongside a live payslip.
ALTER TABLE emp_payslip DROP CONSTRAINT IF EXISTS uq_payslip_emp_month;

CREATE UNIQUE INDEX IF NOT EXISTS uq_payslip_emp_month_active
    ON emp_payslip (emp_no, pay_month)
 WHERE is_active;

-- Supporting indexes for the "show me this month's history" queries.
CREATE INDEX IF NOT EXISTS idx_payroll_run_month_attempt
    ON payroll_run (pay_month, run_type, attempt_no);

CREATE INDEX IF NOT EXISTS idx_payroll_run_entry_active
    ON payroll_run_entry (run_id) WHERE is_active;


-- ───────────────────────────────────────────────────────────────────────────────
-- 5. STRUCTURED AUDIT TRAIL
-- ───────────────────────────────────────────────────────────────────────────────
-- Replaces string-appending run detail into payroll_run.remarks, which was neither
-- queryable nor diffable and grew unbounded across attempts.

CREATE TABLE IF NOT EXISTS payroll_run_audit (
    id                       BIGSERIAL PRIMARY KEY,
    run_id                   BIGINT      NOT NULL,
    attempt_no               INTEGER,
    pay_month                VARCHAR(7)  NOT NULL,

    -- CREATE | COMPUTE | APPROVE | UNAPPROVE | PUBLISH | RECALL | DISCARD | RECOMPUTE | FAIL
    action                   VARCHAR(30) NOT NULL,
    from_status              VARCHAR(20),
    to_status                VARCHAR(20),

    actor_emp_no             VARCHAR(50),
    actor_username           VARCHAR(100),
    action_at                TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- Mandatory for recall / discard / unapprove and for any privileged override.
    reason                   TEXT,

    -- ALL, or the number of employees when a selective rerun was scoped.
    scope                    VARCHAR(30),
    employee_count           INTEGER,
    skipped_count            INTEGER,
    failed_count             INTEGER,

    -- Run totals, so Finance can reconcile without re-summing the entries.
    sum_gross                NUMERIC(18,2),
    sum_deductions           NUMERIC(18,2),
    sum_net                  NUMERIC(18,2),

    -- Which attendance snapshot and which norms this attempt consumed. Without
    -- these, a rerun after an attendance correction cannot be explained.
    attendance_finalized_at  TIMESTAMP,
    pf_norms_effective_from  DATE,
    esi_norms_effective_from DATE,

    -- TRUE when any employee fell back to non-finalized attendance. Should always
    -- be FALSE for a production run once the finalization gate is enforced; kept as
    -- a column so a violation is visible in data rather than only in logs.
    used_draft_attendance    BOOLEAN     NOT NULL DEFAULT FALSE,

    duration_ms              BIGINT,
    engine_version           VARCHAR(30),

    created_date_time        TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by               VARCHAR(100),
    updated_date_time        TIMESTAMP,
    updated_by               VARCHAR(100),

    CONSTRAINT fk_payroll_run_audit_run
        FOREIGN KEY (run_id) REFERENCES payroll_run (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_payroll_run_audit_run    ON payroll_run_audit (run_id);
CREATE INDEX IF NOT EXISTS idx_payroll_run_audit_month  ON payroll_run_audit (pay_month);
CREATE INDEX IF NOT EXISTS idx_payroll_run_audit_action ON payroll_run_audit (action);
CREATE INDEX IF NOT EXISTS idx_payroll_run_audit_at     ON payroll_run_audit (action_at);

COMMENT ON TABLE payroll_run_audit IS
    'Queryable audit trail for payroll run transitions: who did what, when, why, to how many employees, and what it cost.';


-- ───────────────────────────────────────────────────────────────────────────────
-- 6. HOLIDAY_WORKED in the monthly attendance summary
-- ───────────────────────────────────────────────────────────────────────────────
-- Holiday working is already detected upstream via the HOLIDAY_PUNCH anomaly flag
-- and is HR-approved. What was missing is propagation: consolidation mapped
-- HOLIDAY -> +1 holiday_days regardless of whether the day was worked, so by the
-- time payroll read the summary a worked holiday was indistinguishable from an
-- unworked one and the 2x entitlement could not be paid.

ALTER TABLE emp_attend_monthly_summary
    ADD COLUMN IF NOT EXISTS holiday_worked_days INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS week_off_days_paid  NUMERIC(6,2);

COMMENT ON COLUMN emp_attend_monthly_summary.holiday_worked_days IS
    'Holidays on which the employee actually worked. Paid at 2x by the salary engine.';
COMMENT ON COLUMN emp_attend_monthly_summary.week_off_days_paid IS
    'Week-off days that qualified under the one-per-six-working-days rule. NULL means the rule has not been applied yet, and the salary engine falls back to week_off_days.';


-- ───────────────────────────────────────────────────────────────────────────────
-- 7. EFFECTIVE-DATED BENEFIT NORMS
-- ───────────────────────────────────────────────────────────────────────────────
-- master_benefits_norms.benefit_name is UNIQUE, so only one PF row can ever exist
-- and effective_from is decorative. The real reference data proves this is broken
-- TODAY, not merely after some future rate change: ESI is w.e.f. 01/07/2019 and PF
-- w.e.f. 01/08/2020, so a single "latest active" lookup cannot serve both.
--
-- Re-key on (benefit_name, effective_from) so a rate change becomes a new row and
-- a retro or arrears run selects the norms that actually applied to that month.

ALTER TABLE master_benefits_norms DROP CONSTRAINT IF EXISTS uk_bn_benefit_name;

ALTER TABLE master_benefits_norms
    ADD COLUMN IF NOT EXISTS effective_to DATE;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE tablename = 'master_benefits_norms'
           AND indexname = 'uq_bn_benefit_effective_from'
    ) THEN
        CREATE UNIQUE INDEX uq_bn_benefit_effective_from
            ON master_benefits_norms (benefit_name, effective_from);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_bn_name_eff
    ON master_benefits_norms (benefit_name, effective_from DESC);

COMMENT ON COLUMN master_benefits_norms.effective_to IS
    'Optional end date. Norms selection uses the latest effective_from on or before the pay month, so this is informational.';
