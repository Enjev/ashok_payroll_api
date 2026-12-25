-- 1. A machine's punches only count in attendance from a date HR chooses when switching it on, so
--    old punches waiting in the inbox can never undo corrections HR made by hand.
ALTER TABLE attendance_devices ADD COLUMN push_count_from DATE;
COMMENT ON COLUMN attendance_devices.push_count_from IS 'Punches before this date are stored but never counted; required while push_processing_enabled is true';
-- Machines already switched on keep counting from today (none are in production; this is for test machines).
UPDATE attendance_devices SET push_count_from = CURRENT_DATE WHERE push_processing_enabled = TRUE;

ALTER TABLE device_punch_inbox DROP CONSTRAINT chk_device_punch_inbox_status;
ALTER TABLE device_punch_inbox ADD CONSTRAINT chk_device_punch_inbox_status CHECK (processing_status IN
    ('PENDING', 'PROCESSED', 'DUPLICATE', 'UNMATCHED', 'REVIEW', 'ERROR', 'SKIPPED'));

-- 2. Every line a machine sent that we could not read, kept as received.
CREATE TABLE device_rejected_line (
    line_id     BIGSERIAL PRIMARY KEY,
    device_id   BIGINT       NOT NULL REFERENCES attendance_devices (device_id),
    raw_line    VARCHAR(500) NOT NULL,
    line_hash   CHAR(32)     NOT NULL,
    source_ip   VARCHAR(64),
    received_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    dismissed   BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_device_rejected_line UNIQUE (device_id, line_hash)
);
CREATE INDEX idx_device_rejected_line_open ON device_rejected_line (line_id DESC) WHERE dismissed = FALSE;
COMMENT ON TABLE device_rejected_line IS 'Punch lines a machine pushed that could not be read; kept so none is silently lost';
