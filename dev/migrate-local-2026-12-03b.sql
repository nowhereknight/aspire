-- Local development database only (H2). Phase 7 (owner, 2026-12-03):
--   line.crew_with_line_id: main lines that share one crew have one roster;
--   roster_day status NOT_RUN: the line does not run that date + shift.
-- Same as db/01_schema_and_seed.sql. Back up first (H2 BACKUP TO).
ALTER TABLE line ADD COLUMN crew_with_line_id NUMBER(19);
ALTER TABLE line ADD CONSTRAINT fk_line_crew_with FOREIGN KEY (crew_with_line_id) REFERENCES line (line_id);
ALTER TABLE roster_day DROP CONSTRAINT ck_roster_status;
ALTER TABLE roster_day ADD CONSTRAINT ck_roster_status CHECK (status IN ('DRAFT','CONFIRMED','NOT_RUN'));
