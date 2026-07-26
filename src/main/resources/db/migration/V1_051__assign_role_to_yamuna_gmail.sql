-- =====================================================
-- FIX FOR YAMUNA@GMAIL.COM (Role Assignment)
-- =====================================================

-- The previous script missed the check for 'yamuna@gmail.com' vs 'yamuna'
-- This ensures the specific user 'yamuna@gmail.com' gets the EMPLOYEE role

INSERT INTO auth_user_role (user_id, role_id)
SELECT 
    u.user_id,
    r.role_id
FROM auth_user u
CROSS JOIN auth_role r
WHERE LOWER(u.username) = 'yamuna@gmail.com' 
  AND r.role_code = 'EMPLOYEE'
  AND NOT EXISTS (
      SELECT 1 FROM auth_user_role aur 
      WHERE aur.user_id = u.user_id AND aur.role_id = r.role_id
  );
