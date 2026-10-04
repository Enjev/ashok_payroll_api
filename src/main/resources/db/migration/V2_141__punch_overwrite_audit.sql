-- V2_141 - Audit trail for direct punch overwrites (O-24).
--
-- POST /attendance/punch/overwrite replaces every punch of an employee's day with a new IN/OUT
-- pair without an approval step. The product decision is to keep it direct but make it
-- accountable: a reason is mandatory and every overwrite writes one row here with who, when,
-- which employee/day, the punches that were removed and the new IN/OUT.
--
-- Append-only. Idempotent (IF NOT EXISTS).

CREATE TABLE IF NOT EXISTS attendance_punch_overwrite_audit (
    id                 BIGSERIAL PRIMARY KEY,
    emp_no             VARCHAR(50)  NOT NULL,
    attend_date        DATE         NOT NULL,
    actor_username     VARCHAR(100),
    actor_emp_no       VARCHAR(50),
    action_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reason             VARCHAR(500) NOT NULL,
    -- JSON array of the punches that were removed:
    -- [{"punchId":1,"punchTime":"2026-10-04T09:01:00","direction":"IN","source":"DEVICE","deviceId":"D1"}]
    old_punches        TEXT,
    old_punch_count    INTEGER      NOT NULL DEFAULT 0,
    new_in_time        TIME,
    new_out_time       TIME,
    created_date_time  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by         VARCHAR(100),
    updated_date_time  TIMESTAMP,
    updated_by         VARCHAR(100)
);

CREATE INDEX IF NOT EXISTS idx_punch_overwrite_audit_emp_date
    ON attendance_punch_overwrite_audit (emp_no, attend_date);
CREATE INDEX IF NOT EXISTS idx_punch_overwrite_audit_at
    ON attendance_punch_overwrite_audit (action_at);

COMMENT ON TABLE attendance_punch_overwrite_audit IS
    'Append-only audit of direct punch overwrites: who, when, employee/day, removed punches, new IN/OUT and the mandatory reason.';
