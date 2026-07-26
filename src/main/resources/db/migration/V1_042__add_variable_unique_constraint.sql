-- =====================================================
-- Migration: V1_042__add_variable_unique_constraint.sql
-- Description: Add unique constraint to prevent duplicate variable names
-- Date: 2026-01-04
-- =====================================================

-- Unique index for variable names (case-insensitive)
CREATE UNIQUE INDEX idx_variable_unique_name 
ON master_variable (LOWER(variable_name));

-- Add comment for documentation
COMMENT ON INDEX idx_variable_unique_name IS 'Ensures variable names are unique (case-insensitive)';
