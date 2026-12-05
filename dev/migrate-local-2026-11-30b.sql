-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database up to
-- db/01_schema_and_seed.sql without rebuilding it (local test data is kept).
--
-- 2026-11-30 (b): rosters start by themselves at each shift start, so
--   roster_day.created_by and roster_assignment.updated_by may be blank
--   (blank = ASPIRE did it, not a person).
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice.
-- =====================================================================

ALTER TABLE roster_day ALTER COLUMN created_by SET NULL;
ALTER TABLE roster_assignment ALTER COLUMN updated_by SET NULL;
