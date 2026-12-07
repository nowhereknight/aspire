-- LOCAL DEVELOPMENT DATABASE ONLY (owner, 2026-12-05): planned absences, excuses and 4-hour slots.
-- Same change as db/01_schema_and_seed.sql (CHANGE LOG 2026-12-05, reason_code + ABSENCE_SLOT_HOURS).
-- Back up first (H2 BACKUP TO), then run with H2 RunScript.

ALTER TABLE planned_absence ADD reason_code VARCHAR2(20 CHAR);
ALTER TABLE planned_absence ADD CONSTRAINT ck_pa_reason
    CHECK (reason_code IS NULL OR reason_code IN ('DOCTOR','IMMIGRATION','PERSONAL','OTHER'));

INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('ABSENCE_SLOT_HOURS', '4', 'Planned absences: arrive / leave only every this many hours from the shift start (owner, 2026-12-05)');
