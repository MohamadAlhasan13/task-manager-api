-- Spec section 11: disable unused Supabase public data access.
-- RLS is enabled with NO policies, so Supabase's Data API roles (anon, authenticated) can read
-- and write nothing. The backend connects as the table owner, which RLS does not apply to
-- (no FORCE ROW LEVEL SECURITY), so the API is unaffected.
-- Authorization is still enforced by the backend; RLS is only a second line of defence.
-- Plain PostgreSQL supports the same statements, so this runs in every environment.

ALTER TABLE users           ENABLE ROW LEVEL SECURITY;
ALTER TABLE projects        ENABLE ROW LEVEL SECURITY;
ALTER TABLE project_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE tasks           ENABLE ROW LEVEL SECURITY;
ALTER TABLE comments        ENABLE ROW LEVEL SECURITY;
