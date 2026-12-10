-- Local dev database only (2026-12-10): a line may be marked started ("Confirm roster · Start
-- line") once at least this percent of its spots have someone present (owner: 50 %, may change).
-- Back up first (H2 BACKUP TO), then run with org.h2.tools.RunScript (MODE=Oracle in the URL).

INSERT INTO app_setting (setting_key, setting_value, description)
SELECT 'ROSTER_MIN_START_PERCENT', '50', 'A line may be started with at least this percent of its spots covered (owner, 2026-12-10)'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM app_setting WHERE setting_key = 'ROSTER_MIN_START_PERCENT');
