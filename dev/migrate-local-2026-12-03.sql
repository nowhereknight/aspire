-- Local development database only (H2). Owner decision 2026-12-03:
-- an SV may approve an assessment they recorded themselves.
-- Same value as the seed in db/01_schema_and_seed.sql. ADMIN can still change it
-- on the Settings screen.
UPDATE app_setting
   SET setting_value = 'Y',
       description = 'Can an SV approve an assessment they recorded? Yes (owner, 2026-12-03)'
 WHERE setting_key = 'ALLOW_SELF_APPROVAL';
