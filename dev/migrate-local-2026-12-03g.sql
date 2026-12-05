-- Local development database only (H2). Versatility ranking (owner, 2026-12-03): L counts
-- 0.5 and I 0.25 of a U. Same as db/01_schema_and_seed.sql. Back up first (H2 BACKUP TO).
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('VERSATILITY_L_PERCENT', '50', 'Versatility ranking: an L counts this percent of a U (owner, 2026-12-03)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('VERSATILITY_I_PERCENT', '25', 'Versatility ranking: an I counts this percent of a U (owner, 2026-12-03)');
