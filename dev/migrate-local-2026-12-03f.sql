-- Local development database only (H2). Phase 10 (owner, 2026-12-03): versatility ranking,
-- an O counts more than a U. Same as db/01_schema_and_seed.sql. Back up first (H2 BACKUP TO).
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('VERSATILITY_O_PERCENT', '150', 'Versatility ranking: an O counts this percent of a U (owner, 2026-12-03: O counts more)');
