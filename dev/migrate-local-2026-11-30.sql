-- =====================================================================
-- DEVELOPMENT ONLY: brings an EXISTING local H2 database (built before
-- 2026-11-30) up to db/01_schema_and_seed.sql without rebuilding it, so local
-- test data (imported employees, areas, line leaders, passwords) is kept.
--
-- Adds what 01 gained on 2026-11-30:
--   - certification.rating_quality / _safety / _cycle / _standard
--   - setting ROSTER_CONFIRM_MINUTES = 30
--   - lunch windows Day 10:30-11:15, Night 22:30-23:15 (were placeholders)
--
-- Production never runs this (01 is run there once, already complete).
-- Safe to run twice: every step checks first.
-- =====================================================================

ALTER TABLE certification ADD COLUMN IF NOT EXISTS rating_quality  VARCHAR2(10 CHAR);
ALTER TABLE certification ADD COLUMN IF NOT EXISTS rating_safety   VARCHAR2(10 CHAR);
ALTER TABLE certification ADD COLUMN IF NOT EXISTS rating_cycle    VARCHAR2(10 CHAR);
ALTER TABLE certification ADD COLUMN IF NOT EXISTS rating_standard VARCHAR2(10 CHAR);

ALTER TABLE certification DROP CONSTRAINT IF EXISTS ck_cert_ratings;
ALTER TABLE certification ADD CONSTRAINT ck_cert_ratings CHECK (
    (rating_quality IS NULL OR rating_quality IN ('GOOD','OK','NEEDS_WORK'))
    AND (rating_safety IS NULL OR rating_safety IN ('GOOD','OK','NEEDS_WORK'))
    AND (rating_cycle IS NULL OR rating_cycle IN ('GOOD','OK','NEEDS_WORK'))
    AND (rating_standard IS NULL OR rating_standard IN ('GOOD','OK','NEEDS_WORK')));

INSERT INTO app_setting (setting_key, setting_value, description)
    SELECT 'ROSTER_CONFIRM_MINUTES', '30', 'Rosters must be confirmed within this many minutes of the shift start'
    FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM app_setting WHERE setting_key = 'ROSTER_CONFIRM_MINUTES');

-- Lunch: only the seeded placeholder rows are changed (times an ADMIN already
-- changed on the Shifts and breaks screen are left alone).
UPDATE shift_break SET start_time = '10:30', end_time = '11:15'
    WHERE shift_code = 'DAY' AND name_en = 'Lunch' AND start_time = '11:30' AND end_time = '12:00';
UPDATE shift_break SET start_time = '22:30', end_time = '23:15'
    WHERE shift_code = 'NIGHT' AND name_en = 'Lunch' AND start_time = '23:30' AND end_time = '00:00';
