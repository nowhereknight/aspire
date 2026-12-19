-- Local H2 database only (owner, 2026-12-10): the home page background a person picked.
-- Back up first: aspiredb-2026-12-10-before-home-background.zip. Same change as db/01 (CHANGE LOG 2026-12-10).
ALTER TABLE employee ADD COLUMN IF NOT EXISTS home_background CHAR(1);
ALTER TABLE employee ADD CONSTRAINT IF NOT EXISTS ck_employee_home_bg CHECK (home_background IN ('0','1','2','3'));
