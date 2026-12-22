-- LOCAL TEST DATABASE ONLY: blank start for testing (owner, 2026-12-04).
-- Empties every certification (and their signatures, questionnaires) and every roster
-- (assignments, drivers placed, stops, lunch cover, overtime plans and swaps).
-- Keeps: plant structure, employees, users and passwords, line leaders, areas, forklift
-- driver pool, layouts, settings, clock-ins, imports and the audit log.
-- Never run this against the production database. Take a backup first.

DELETE FROM shift_evaluation;
DELETE FROM overtime_swap;
DELETE FROM overtime_need;
DELETE FROM roster_crew_plan;
DELETE FROM roster_driver;
DELETE FROM roster_break_run;
DELETE FROM roster_stop;
DELETE FROM roster_line_off;
DELETE FROM roster_assignment;
DELETE FROM roster_day;
UPDATE certification SET superseded_by_id = NULL;
DELETE FROM certification;
DELETE FROM signature;
COMMIT;
