-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database up to
-- db/01_schema_and_seed.sql without rebuilding it (local test data is kept).
--
-- 2026-12-02 (c, owner): pallets go in and out of an autoloader at the same place, so
--   there is one symbol (kind AUTOLOADER: an IN arrow and an OUT arrow) instead of
--   separate "pallets in" / "pallets out" ones. Old symbols become AUTOLOADER.
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice. Run it with the app's connection settings (MODE=Oracle), e.g.
--   java -cp h2-2.2.224.jar org.h2.tools.RunScript -user sa -script this-file
--        -url "jdbc:h2:~/aspire-dev/aspiredb;MODE=Oracle;DEFAULT_NULL_ORDERING=HIGH;AUTO_SERVER=TRUE"
-- =====================================================================

ALTER TABLE layout_marker DROP CONSTRAINT IF EXISTS ck_marker_kind;
UPDATE layout_marker SET kind = 'AUTOLOADER';
ALTER TABLE layout_marker ADD CONSTRAINT ck_marker_kind CHECK (kind IN ('AUTOLOADER'));
