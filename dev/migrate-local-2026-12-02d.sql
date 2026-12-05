-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database up to
-- db/01_schema_and_seed.sql without rebuilding it (local test data is kept).
--
-- 2026-12-02 (d, owner): an autoloader is drawn as a rectangle with the IN / OUT arrows
--   inside: layout_marker gets w_pct / h_pct, and x_pct / y_pct become its left / top.
--   Older symbols (a point) become a small 4 % x 4 % box around that point.
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice. Run it with the app's connection settings (MODE=Oracle), e.g.
--   java -cp h2-2.2.224.jar org.h2.tools.RunScript -user sa -script this-file
--        -url "jdbc:h2:~/aspire-dev/aspiredb;MODE=Oracle;DEFAULT_NULL_ORDERING=HIGH;AUTO_SERVER=TRUE"
-- =====================================================================

ALTER TABLE layout_marker DROP CONSTRAINT IF EXISTS ck_marker_pos;
ALTER TABLE layout_marker ADD COLUMN IF NOT EXISTS w_pct NUMBER(7,3);
ALTER TABLE layout_marker ADD COLUMN IF NOT EXISTS h_pct NUMBER(7,3);
UPDATE layout_marker SET x_pct = GREATEST(0, LEAST(96, x_pct - 2)), y_pct = GREATEST(0, LEAST(96, y_pct - 2)),
    w_pct = 4, h_pct = 4 WHERE w_pct IS NULL;
ALTER TABLE layout_marker ALTER COLUMN w_pct SET NOT NULL;
ALTER TABLE layout_marker ALTER COLUMN h_pct SET NOT NULL;
ALTER TABLE layout_marker ADD CONSTRAINT IF NOT EXISTS ck_marker_box CHECK (x_pct >= 0 AND y_pct >= 0
    AND w_pct > 0 AND h_pct > 0 AND x_pct + w_pct <= 100.001 AND y_pct + h_pct <= 100.001);
