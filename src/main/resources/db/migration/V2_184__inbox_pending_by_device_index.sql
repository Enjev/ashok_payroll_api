-- The processing pass reads pending punches machine by machine, only for machines with counting on.
-- This index lets it do that without reading the history other machines uploaded while their
-- counting is off (each machine sends its whole history, tens of thousands of rows, on first contact).
CREATE INDEX IF NOT EXISTS idx_device_punch_inbox_pending_device
    ON device_punch_inbox (device_id, inbox_id) WHERE processing_status = 'PENDING';
