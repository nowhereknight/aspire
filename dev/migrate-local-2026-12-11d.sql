-- Local development database only (H2). 2026-12-11 (owner): page colour of the Plain look.
-- Back up first: BACKUP TO 'C:/Users/user/aspire-dev/backups/aspiredb-2026-12-11-before-plain-tint.zip';
ALTER TABLE employee ADD COLUMN IF NOT EXISTS plain_tint VARCHAR2(10 CHAR);
ALTER TABLE employee ADD CONSTRAINT IF NOT EXISTS ck_employee_plain_tint
    CHECK (plain_tint IN ('WHITE','CLOUD','SKY','LAVENDER','SAGE','SAND'));
