-- Add is_restricted_holiday column to master_holiday table
-- Restricted holidays are optional - employees can choose to work on these days
-- and use the "Restricted Holiday" leave type on another day instead

ALTER TABLE master_holiday 
ADD COLUMN is_restricted_holiday BOOLEAN DEFAULT FALSE NOT NULL;

-- Add index for querying restricted holidays
CREATE INDEX idx_holiday_restricted ON master_holiday(is_restricted_holiday);

-- Add comment for documentation
COMMENT ON COLUMN master_holiday.is_restricted_holiday IS 'Indicates if this is a restricted/optional holiday. Employees can work on restricted holidays and avail leave on another day using Restricted Holiday leave type.';

