-- Local development database only (H2). 2026-12-11 (owner): critical quality defects.
-- A critical defect asks everyone who works on its lines (or its section) after the first crews to sign
-- the latest occurrence too ("people added to the roster afterwards sign too").
-- Back up first: BACKUP TO 'C:/Users/user/aspire-dev/backups/aspiredb-2026-12-11-before-critical-defects.zip';
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS critical_yn CHAR(1) DEFAULT 'N' NOT NULL;
ALTER TABLE quality_defect ADD CONSTRAINT IF NOT EXISTS ck_qd_critical CHECK (critical_yn IN ('Y','N'));
