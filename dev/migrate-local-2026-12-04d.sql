-- LOCAL DEVELOPMENT DATABASE ONLY (owner, 2026-12-04): optional sections.
-- Same change as db/01_schema_and_seed.sql (CHANGE LOG 2026-12-04, section.optional_yn).
-- Back up first (H2 BACKUP TO), then run with H2 RunScript.

ALTER TABLE section ADD COLUMN optional_yn CHAR(1) DEFAULT 'N' NOT NULL;
ALTER TABLE section ADD CONSTRAINT ck_section_optional CHECK (optional_yn IN ('Y','N'));
COMMIT;
