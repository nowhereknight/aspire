-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database up to
-- db/01_schema_and_seed.sql without rebuilding it (local test data is kept).
--
-- 2026-12-01 (owner):
--   - stations: "Is buffing station?", "Is welding/inspecting station?",
--     "Is taping/inspection/grinding station?" and a descriptor;
--   - minimum qualified per shift: default 3. Sections still at the old default 0
--     become 3 (a 0 typed on purpose cannot be told apart; check on screen).
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice. Run it with the app's connection settings (MODE=Oracle), e.g.
--   java -cp h2-2.2.224.jar org.h2.tools.RunScript -user sa -script this-file
--        -url "jdbc:h2:~/aspire-dev/aspiredb;MODE=Oracle;DEFAULT_NULL_ORDERING=HIGH;AUTO_SERVER=TRUE"
-- =====================================================================

ALTER TABLE station ADD COLUMN IF NOT EXISTS buffing_yn CHAR(1) DEFAULT 'N' NOT NULL;
ALTER TABLE station ADD COLUMN IF NOT EXISTS welding_yn CHAR(1) DEFAULT 'N' NOT NULL;
ALTER TABLE station ADD COLUMN IF NOT EXISTS taping_yn  CHAR(1) DEFAULT 'N' NOT NULL;
ALTER TABLE station ADD COLUMN IF NOT EXISTS descriptor VARCHAR2(200 CHAR);

ALTER TABLE station DROP CONSTRAINT IF EXISTS ck_station_kinds;
ALTER TABLE station ADD CONSTRAINT ck_station_kinds CHECK (buffing_yn IN ('Y','N') AND welding_yn IN ('Y','N')
    AND taping_yn IN ('Y','N'));

ALTER TABLE section ALTER COLUMN min_qualified SET DEFAULT 3;
UPDATE section SET min_qualified = 3 WHERE min_qualified = 0;
