-- Local H2 database only (owner, 2026-12-10): home backgrounds '4'-'6' = gradients.
-- Back up first: aspiredb-2026-12-10-before-gradient-backgrounds.zip. Same change as db/01 (CHANGE LOG 2026-12-10).
ALTER TABLE employee DROP CONSTRAINT IF EXISTS ck_employee_home_bg;
ALTER TABLE employee ADD CONSTRAINT ck_employee_home_bg CHECK (home_background IN ('0','1','2','3','4','5','6'));
