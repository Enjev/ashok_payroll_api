-- =====================================================
-- Migration: V1_XXX__add_can_login_column.sql
-- Description: Add can_login column to auth_user table
-- Date: 2026-01-22
-- =====================================================

ALTER TABLE auth_user
ADD COLUMN can_login BOOLEAN NOT NULL DEFAULT FALSE;

-- Add comment for documentation
COMMENT ON COLUMN auth_user.can_login IS 'Explicitly controls if user can login (must be true along with is_active)';
