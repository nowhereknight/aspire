-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database up to
-- db/01_schema_and_seed.sql without rebuilding it (local test data is kept).
--
-- 2026-12-01 (e, owner): area pictures replace the single plant map.
--   layout_image.area_id (a picture belongs to a line OR an area) and
--   area.layout_from_area_id (an area can use another area's picture).
--   Any old plant map (line_id empty) is removed with its boxes.
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice. Run it with the app's connection settings (MODE=Oracle), e.g.
--   java -cp h2-2.2.224.jar org.h2.tools.RunScript -user sa -script this-file
--        -url "jdbc:h2:~/aspire-dev/aspiredb;MODE=Oracle;DEFAULT_NULL_ORDERING=HIGH;AUTO_SERVER=TRUE"
-- =====================================================================

ALTER TABLE area ADD COLUMN IF NOT EXISTS layout_from_area_id NUMBER(19);
ALTER TABLE area ADD CONSTRAINT IF NOT EXISTS fk_area_layout_from
    FOREIGN KEY (layout_from_area_id) REFERENCES area (area_id);

DELETE FROM layout_spot WHERE image_id IN (SELECT image_id FROM layout_image WHERE line_id IS NULL);
DELETE FROM layout_image WHERE line_id IS NULL;

ALTER TABLE layout_image ADD COLUMN IF NOT EXISTS area_id NUMBER(19);
ALTER TABLE layout_image ADD CONSTRAINT IF NOT EXISTS uq_layout_image_area UNIQUE (area_id);
ALTER TABLE layout_image ADD CONSTRAINT IF NOT EXISTS fk_layout_image_area
    FOREIGN KEY (area_id) REFERENCES area (area_id);
ALTER TABLE layout_image ADD CONSTRAINT IF NOT EXISTS ck_layout_image_owner
    CHECK ((line_id IS NOT NULL AND area_id IS NULL) OR (line_id IS NULL AND area_id IS NOT NULL));
