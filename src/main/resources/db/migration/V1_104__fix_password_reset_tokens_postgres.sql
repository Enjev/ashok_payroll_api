-- =============================================================
-- V1_104 — Fix password_reset_tokens table for PostgreSQL
-- The original V1_058 was written in MySQL syntax (AUTO_INCREMENT,
-- ENGINE=InnoDB, inline INDEX) and cannot run on PostgreSQL.
-- This migration safely drops any broken version and recreates
-- the table in correct PostgreSQL syntax.
-- =============================================================

DROP TABLE IF EXISTS password_reset_tokens CASCADE;

CREATE TABLE password_reset_tokens (
    id          BIGSERIAL PRIMARY KEY,
    token       VARCHAR(255) NOT NULL,
    user_id     BIGINT       NOT NULL,
    email       VARCHAR(255) NOT NULL,
    expires_at  TIMESTAMP    NOT NULL,
    used        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    used_at     TIMESTAMP,

    CONSTRAINT uq_password_reset_token UNIQUE (token),
    CONSTRAINT fk_password_reset_user
        FOREIGN KEY (user_id)
        REFERENCES auth_user (user_id)
        ON DELETE CASCADE
);

CREATE INDEX idx_prt_token      ON password_reset_tokens (token);
CREATE INDEX idx_prt_user_id    ON password_reset_tokens (user_id);
CREATE INDEX idx_prt_expires_at ON password_reset_tokens (expires_at);
