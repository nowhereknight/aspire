-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database up to
-- db/01_schema_and_seed.sql without rebuilding it (local test data is kept).
--
-- 2026-12-01 (c, owner): station.co2_yn "Is there CO2 weld inspection?"; like the
--   other kinds of work it makes the station critical.
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice. Run it with the app's connection settings (MODE=Oracle), e.g.
--   java -cp h2-2.2.224.jar org.h2.tools.RunScript -user sa -script this-file
--        -url "jdbc:h2:~/aspire-dev/aspiredb;MODE=Oracle;DEFAULT_NULL_ORDERING=HIGH;AUTO_SERVER=TRUE"
-- =====================================================================

ALTER TABLE station ADD COLUMN IF NOT EXISTS co2_yn CHAR(1) DEFAULT 'N' NOT NULL;

ALTER TABLE station DROP CONSTRAINT IF EXISTS ck_station_kinds;
ALTER TABLE station ADD CONSTRAINT ck_station_kinds CHECK (buffing_yn IN ('Y','N') AND welding_yn IN ('Y','N')
    AND taping_yn IN ('Y','N') AND co2_yn IN ('Y','N'));

ALTER TABLE station DROP CONSTRAINT IF EXISTS ck_station_buff_weld_critical;
ALTER TABLE station ADD CONSTRAINT ck_station_buff_weld_critical
    CHECK (critical_yn = 'Y' OR (buffing_yn = 'N' AND welding_yn = 'N' AND taping_yn = 'N' AND co2_yn = 'N'));
