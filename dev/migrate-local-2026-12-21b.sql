-- Local development database only (H2, MySQL mode). 2026-12-21 (owner): attendance still pending
-- 15 minutes after the shift start (6:45 AM / PM) is marked absent by ASPIRE (source AUTO).
-- Back up first: BACKUP TO 'C:/Users/user/aspire-dev/backups/aspirelocal-2026-12-21-before-auto-absent.zip';
ALTER TABLE attendance_mark DROP CONSTRAINT IF EXISTS ck_am_src;
ALTER TABLE attendance_mark ADD CONSTRAINT ck_am_src CHECK (source IN ('MANUAL','PUNCH','AUTO'));
INSERT INTO app_setting (setting_key, setting_value, description)
SELECT 'ATTENDANCE_ABSENT_MINUTES', '15', 'Attendance still pending this long after the shift start is marked absent (owner, 2026-12-21)'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM app_setting WHERE setting_key = 'ATTENDANCE_ABSENT_MINUTES');
