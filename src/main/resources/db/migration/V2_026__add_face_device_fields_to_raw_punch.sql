ALTER TABLE emp_attend_raw_punch
ADD COLUMN IF NOT EXISTS face_match_confidence numeric(5,4),
ADD COLUMN IF NOT EXISTS face_device_id varchar(100),
ADD COLUMN IF NOT EXISTS punch_source varchar(20);
