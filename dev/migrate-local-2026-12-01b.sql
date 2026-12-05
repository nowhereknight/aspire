-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database up to
-- db/01_schema_and_seed.sql without rebuilding it (local test data is kept).
--
-- 2026-12-01 (b, owner): buffing, welding/inspecting and taping/inspection/grinding
--   stations are always critical; any other critical station keeps a reason
--   (station.critical_reason).
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice. Run it with the app's connection settings (MODE=Oracle), e.g.
--   java -cp h2-2.2.224.jar org.h2.tools.RunScript -user sa -script this-file
--        -url "jdbc:h2:~/aspire-dev/aspiredb;MODE=Oracle;DEFAULT_NULL_ORDERING=HIGH;AUTO_SERVER=TRUE"
-- =====================================================================

ALTER TABLE station ADD COLUMN IF NOT EXISTS critical_reason VARCHAR2(200 CHAR);

-- Stations of those kinds marked before this rule become critical.
UPDATE station SET critical_yn = 'Y'
    WHERE critical_yn = 'N' AND (buffing_yn = 'Y' OR welding_yn = 'Y' OR taping_yn = 'Y');

ALTER TABLE station DROP CONSTRAINT IF EXISTS ck_station_buff_weld_critical;
ALTER TABLE station ADD CONSTRAINT ck_station_buff_weld_critical
    CHECK (critical_yn = 'Y' OR (buffing_yn = 'N' AND welding_yn = 'N' AND taping_yn = 'N'));
