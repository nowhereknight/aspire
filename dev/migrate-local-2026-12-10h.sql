-- Local H2 database only (owner, 2026-12-10): home background '9' = Sky glass.
-- Back up first: aspiredb-2026-12-10-before-sky-glass.zip. Same change as db/01 (CHANGE LOG 2026-12-10).
ALTER TABLE employee DROP CONSTRAINT IF EXISTS ck_employee_home_bg;
ALTER TABLE employee ADD CONSTRAINT ck_employee_home_bg CHECK (home_background IN ('0','1','2','3','4','5','6','7','8','9'));
