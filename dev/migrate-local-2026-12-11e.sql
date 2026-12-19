-- Local development database only (H2). 2026-12-11 (owner): Floor trainings.
-- Quality defects become "Quality" floor trainings; "General" floor trainings (e.g. no overstacking) share the
-- tables: a title instead of category + type, no where found / root cause.
-- Back up first: BACKUP TO 'C:/Users/user/aspire-dev/backups/aspiredb-2026-12-11-before-floor-trainings.zip';
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS kind_code VARCHAR2(10 CHAR) DEFAULT 'QUALITY' NOT NULL;
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS title VARCHAR2(200 CHAR);
ALTER TABLE quality_defect ALTER COLUMN category_code SET NULL;
ALTER TABLE quality_defect ALTER COLUMN type_code SET NULL;
ALTER TABLE quality_defect ADD CONSTRAINT IF NOT EXISTS ck_qd_kind CHECK ((kind_code = 'QUALITY' AND category_code IS NOT NULL AND type_code IS NOT NULL)
    OR (kind_code = 'GENERAL' AND title IS NOT NULL));
ALTER TABLE quality_occurrence ALTER COLUMN found_at SET NULL;
ALTER TABLE quality_occurrence ALTER COLUMN root_cause SET NULL;