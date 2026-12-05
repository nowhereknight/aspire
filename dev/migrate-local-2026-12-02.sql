-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database up to
-- db/01_schema_and_seed.sql without rebuilding it (local test data is kept).
--
-- 2026-12-02 (owner): a line (or subline) can use another line's layout picture
--   (line.layout_from_line_id); the stations of both lines are marked on it.
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice. Run it with the app's connection settings (MODE=Oracle), e.g.
--   java -cp h2-2.2.224.jar org.h2.tools.RunScript -user sa -script this-file
--        -url "jdbc:h2:~/aspire-dev/aspiredb;MODE=Oracle;DEFAULT_NULL_ORDERING=HIGH;AUTO_SERVER=TRUE"
-- =====================================================================

ALTER TABLE line ADD COLUMN IF NOT EXISTS layout_from_line_id NUMBER(19);
ALTER TABLE line ADD CONSTRAINT IF NOT EXISTS fk_line_layout_from
    FOREIGN KEY (layout_from_line_id) REFERENCES line (line_id);
