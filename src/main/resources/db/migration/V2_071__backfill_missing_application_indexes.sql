-- Backfills indexes that the JPA entities declare via @Table(indexes = ...) but that
-- were never actually captured in a migration — they exist today only because an
-- earlier Hibernate ddl-auto pass created them out-of-band. Without this, a fresh
-- database built from migrations alone (a new environment, or a move to a different
-- DB engine) would silently come up without them.
--
-- All guarded with IF NOT EXISTS: safe to run against the current schema (where most
-- of these already exist) and against a from-scratch one.
--
-- NOTE: master_benefits_norms itself has no CREATE TABLE migration at all (same
-- ddl-auto-only history as everything else found this session) — its indexes below
-- are backfilled for completeness on existing environments, but a from-scratch
-- database still needs that table created first; that is a separate, larger gap.

CREATE INDEX IF NOT EXISTS idx_auth_entity_active ON auth_entity(is_active);
CREATE INDEX IF NOT EXISTS idx_auth_entity_code ON auth_entity(entity_code);

CREATE INDEX IF NOT EXISTS idx_auth_otp_token_code ON auth_otp_token(otp_code);

CREATE INDEX IF NOT EXISTS idx_token ON password_reset_tokens(token);
CREATE INDEX IF NOT EXISTS idx_user_id ON password_reset_tokens(user_id);
CREATE INDEX IF NOT EXISTS idx_expires_at ON password_reset_tokens(expires_at);

CREATE INDEX IF NOT EXISTS idx_leave_req_dates ON emp_leave_request(from_date, to_date);
CREATE INDEX IF NOT EXISTS idx_leave_req_type ON emp_leave_request(leave_type_id);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'master_benefits_norms') THEN
        CREATE INDEX IF NOT EXISTS idx_bn_benefit_name ON master_benefits_norms(benefit_name);
        CREATE INDEX IF NOT EXISTS idx_bn_status ON master_benefits_norms(status);
        CREATE INDEX IF NOT EXISTS idx_bn_effective_from ON master_benefits_norms(effective_from);
    END IF;
END $$;
