-- V2_055: Add amt_per_day column to master_recommendation table
ALTER TABLE master_recommendation
    ADD COLUMN IF NOT EXISTS amt_per_day NUMERIC(12, 2);
