-- Local development database only (H2). One person per section (owner, 2026-12-03):
--   section.max_people = 1, or 2 where ADMIN allows a second person.
-- Same as db/01_schema_and_seed.sql. Back up first (H2 BACKUP TO).
ALTER TABLE section ADD COLUMN max_people NUMBER(1) DEFAULT 1 NOT NULL;
ALTER TABLE section ADD CONSTRAINT ck_section_maxp CHECK (max_people IN (1, 2));
