-- Local dev database only (2026-12-10): attendance becomes ONE mark per person per work date +
-- shift (owner: "attendance is just a daily flag"; a person on two rosters could be marked twice).
-- Back up first (H2 BACKUP TO), then run with org.h2.tools.RunScript (MODE=Oracle in the URL).
--
-- 1. attendance_mark gets a source (MANUAL = by a TL / SV, PUNCH = clock-in report).
-- 2. Every mark that lived on roster rows (sections and forklift drivers) becomes the person's
--    mark of the day: present if present on any roster, else absent.
-- 3. roster_assignment.attendance now means "allocated" (working on that line): kept as it was on
--    confirmed rosters (PRESENT = worked there; absent + MANUAL while present in the plant = was
--    working on another line); cleared on rosters not confirmed yet (confirming allocates).

ALTER TABLE attendance_mark ADD source VARCHAR2(10 CHAR) DEFAULT 'MANUAL' NOT NULL;
ALTER TABLE attendance_mark ADD CONSTRAINT ck_am_src CHECK (source IN ('MANUAL','PUNCH'));

INSERT INTO attendance_mark (work_date, shift_code, employee_id, attendance, source, marked_by, marked_at)
SELECT a.work_date, a.shift_code, a.employee_id,
       CASE WHEN MAX(CASE WHEN a.attendance = 'PRESENT' THEN 1 ELSE 0 END) = 1 THEN 'PRESENT' ELSE 'ABSENT' END,
       CASE WHEN MIN(a.attendance_src) = 'PUNCH' AND MAX(a.attendance_src) = 'PUNCH' THEN 'PUNCH' ELSE 'MANUAL' END,
       MAX(a.updated_by), MAX(a.updated_at)
FROM roster_assignment a
WHERE a.kind = 'REGULAR' AND a.source NOT IN ('OVERTIME', 'SWAP') AND a.attendance_src IN ('MANUAL', 'PUNCH')
  AND NOT EXISTS (SELECT 1 FROM attendance_mark m WHERE m.employee_id = a.employee_id
                  AND m.work_date = a.work_date AND m.shift_code = a.shift_code)
GROUP BY a.work_date, a.shift_code, a.employee_id;

INSERT INTO attendance_mark (work_date, shift_code, employee_id, attendance, source, marked_by, marked_at)
SELECT r.work_date, r.shift_code, r.employee_id,
       CASE WHEN MAX(CASE WHEN r.attendance = 'PRESENT' THEN 1 ELSE 0 END) = 1 THEN 'PRESENT' ELSE 'ABSENT' END,
       CASE WHEN MIN(r.attendance_src) = 'PUNCH' AND MAX(r.attendance_src) = 'PUNCH' THEN 'PUNCH' ELSE 'MANUAL' END,
       MAX(r.updated_by), MAX(r.updated_at)
FROM roster_driver r
WHERE r.attendance_src IN ('MANUAL', 'PUNCH')
  AND NOT EXISTS (SELECT 1 FROM attendance_mark m WHERE m.employee_id = r.employee_id
                  AND m.work_date = r.work_date AND m.shift_code = r.shift_code)
GROUP BY r.work_date, r.shift_code, r.employee_id;

-- Rosters not confirmed yet: nobody allocated (confirming the roster does it).
UPDATE roster_assignment SET attendance = 'ABSENT', attendance_src = 'NONE'
WHERE kind = 'REGULAR' AND source NOT IN ('OVERTIME', 'SWAP')
  AND roster_id IN (SELECT roster_id FROM roster_day WHERE status <> 'CONFIRMED');

-- Confirmed rosters: PRESENT = worked there (allocated).
UPDATE roster_assignment SET attendance_src = 'MANUAL'
WHERE kind = 'REGULAR' AND source NOT IN ('OVERTIME', 'SWAP') AND attendance = 'PRESENT'
  AND roster_id IN (SELECT roster_id FROM roster_day WHERE status = 'CONFIRMED');

-- Confirmed rosters: not present there = "working on another line" only when present in the
-- plant and marked so by hand (the old "absent here from then"); else simply not allocated.
UPDATE roster_assignment a SET attendance = 'ABSENT', attendance_src = 'NONE'
WHERE a.kind = 'REGULAR' AND a.source NOT IN ('OVERTIME', 'SWAP') AND a.attendance <> 'PRESENT'
  AND a.roster_id IN (SELECT roster_id FROM roster_day WHERE status = 'CONFIRMED')
  AND NOT (a.attendance = 'ABSENT' AND a.attendance_src = 'MANUAL'
           AND EXISTS (SELECT 1 FROM attendance_mark m WHERE m.employee_id = a.employee_id
                       AND m.work_date = a.work_date AND m.shift_code = a.shift_code
                       AND m.attendance = 'PRESENT'));
