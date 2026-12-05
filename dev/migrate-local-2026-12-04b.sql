-- Local development database only (H2). Home page style kept from one sign-in to the
-- next (owner, 2026-12-04): employee.home_style. Same as db/01_schema_and_seed.sql.
-- Back up first (H2 BACKUP TO).
ALTER TABLE employee ADD COLUMN home_style CHAR(1);
ALTER TABLE employee ADD CONSTRAINT ck_employee_home_style CHECK (home_style IN ('1','2','3'));
