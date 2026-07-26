-- =====================================================
-- Migration: V1_041__add_lookup_unique_constraint.sql
-- Description: Add unique constraint to prevent duplicate lookup values within same category
-- Date: 2026-01-04
-- =====================================================

-- Unique index for lookup values within same category (case-insensitive)
-- This prevents duplicate entries like "Human Resources" and "HUMAN RESOURCES" in DEPT category
CREATE UNIQUE INDEX idx_lookup_unique_category_value 
ON master_common_lookup (category_code, LOWER(lookup_value));

-- Add comment for documentation
COMMENT ON INDEX idx_lookup_unique_category_value IS 'Ensures lookup values are unique within same category (case-insensitive)';
