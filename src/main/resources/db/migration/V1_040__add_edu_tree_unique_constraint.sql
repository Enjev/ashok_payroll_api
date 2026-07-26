-- =====================================================
-- Migration: V1_040__add_edu_tree_unique_constraint.sql
-- Description: Add unique constraint to prevent duplicate universities/institutions
-- Date: 2026-01-04
-- =====================================================

-- For UNIVERSITY type: Unique on (LOWER(node_name), node_type) where node_type = 'UNIVERSITY'
-- For INSTITUTION type: Unique on (LOWER(node_name), parent_node_id) - allows same institution name under different universities

-- Create unique index for UNIVERSITY type (case-insensitive, globally unique)
CREATE UNIQUE INDEX idx_edu_tree_unique_university 
ON master_edu_tree (LOWER(node_name)) 
WHERE node_type = 'UNIVERSITY';

-- Create unique index for INSTITUTION type (case-insensitive, scoped to parent university)
-- This allows same institution name under different universities
CREATE UNIQUE INDEX idx_edu_tree_unique_institution 
ON master_edu_tree (LOWER(node_name), parent_node_id) 
WHERE node_type = 'INSTITUTION';

-- Add comment for documentation
COMMENT ON INDEX idx_edu_tree_unique_university IS 'Ensures university names are unique (case-insensitive)';
COMMENT ON INDEX idx_edu_tree_unique_institution IS 'Ensures institution names are unique within same parent university (case-insensitive)';
