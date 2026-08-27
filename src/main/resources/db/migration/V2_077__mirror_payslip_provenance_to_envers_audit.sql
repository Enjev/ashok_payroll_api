-- ═══════════════════════════════════════════════════════════════════════════════
--  Mirror the new payslip provenance columns onto the Envers audit table
-- ═══════════════════════════════════════════════════════════════════════════════
--
--  WHY THIS EXISTS
--
--  EmpPayslip is annotated @Audited (Hibernate Envers), so every payslip has a
--  shadow row in emp_payslip_aud recording each revision. Envers requires the
--  audit table to carry the same columns as the entity, and because
--  spring.jpa.hibernate.ddl-auto is 'validate', the application REFUSES TO BOOT
--  if they drift:
--
--      SchemaManagementException: Schema-validation:
--          missing column [absent_days] in table [emp_payslip_aud]
--
--  V2_076 added the provenance columns to emp_payslip but not to its audit
--  table, so the app failed to start. This migration closes that gap.
--
--  LESSON FOR FUTURE MIGRATIONS: before adding a column to an entity, check
--  whether it is @Audited. If it is, the _aud table needs the same column.
--  Currently @Audited in the salary domain: EmpPayslip, EmpPayslipLine,
--  EmpSalaryAssignment.
--
--  Audit tables are nullable by design — a revision only records what changed —
--  so none of these carry NOT NULL or defaults, including is_active.
-- ═══════════════════════════════════════════════════════════════════════════════

ALTER TABLE emp_payslip_aud
    -- day buckets (STEP 1 of the salary formula)
    ADD COLUMN IF NOT EXISTS worked_days         NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS week_off_days       NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS holiday_days        NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS holiday_worked_days NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS paid_leave_days     NUMERIC(6,2),
    ADD COLUMN IF NOT EXISTS absent_days         NUMERIC(6,2),
    -- proration (STEPS 2 and 4)
    ADD COLUMN IF NOT EXISTS denominator_days    INTEGER,
    ADD COLUMN IF NOT EXISTS paid_weight         NUMERIC(8,2),
    ADD COLUMN IF NOT EXISTS proration_factor    NUMERIC(12,6),
    -- statutory bases and the employer PF split (STEPS 6 and 8)
    ADD COLUMN IF NOT EXISTS pf_base             NUMERIC(15,2),
    ADD COLUMN IF NOT EXISTS esi_base            NUMERIC(15,2),
    ADD COLUMN IF NOT EXISTS pf_eps              NUMERIC(12,2),
    ADD COLUMN IF NOT EXISTS pf_epf              NUMERIC(12,2),
    ADD COLUMN IF NOT EXISTS pf_edli             NUMERIC(12,2),
    ADD COLUMN IF NOT EXISTS pf_admin            NUMERIC(12,2),
    -- configuration that produced the numbers
    ADD COLUMN IF NOT EXISTS salary_type         VARCHAR(20),
    ADD COLUMN IF NOT EXISTS calculation_type    VARCHAR(30),
    ADD COLUMN IF NOT EXISTS computation_notes   TEXT,
    -- attempt model
    ADD COLUMN IF NOT EXISTS is_active           BOOLEAN;
