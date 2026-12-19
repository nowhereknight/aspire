-- =====================================================================
-- LOCAL DEVELOPMENT ONLY: fake employees for trying ASPIRE on your PC.
-- Run by dev\setup-local.ps1 after db/NN_*.sql. NEVER run in production
-- (real employees come from the ADP import).
--
-- Passwords are set by dev\setup-local.ps1 (dev password, see that script).
-- =====================================================================

-- Since 2026-12-19 a person is three rows (shared with AJIN Connect): hr_common.employee,
-- aspire_employee and the ASPIRE role in hr_common.employee_role. "employee" is a view,
-- so the people are typed into seed_people first and copied from there.
CREATE TABLE seed_people (
    associate_id VARCHAR(20), last_name VARCHAR(80), first_name VARCHAR(80),
    last_name_ko VARCHAR(80), first_name_ko VARCHAR(80), name_en_typed_yn CHAR(1) DEFAULT 'N',
    department VARCHAR(100), role_code VARCHAR(20), shift_code VARCHAR(10),
    status VARCHAR(12), hire_date DATE
);

INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9001', 'Admin', 'Dev', 'Production', 'ADMIN', NULL, 'ACTIVE');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9002', 'Supervisor', 'Dev', 'Production', 'SV', 'DAY', 'ACTIVE');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9003', 'Lider', 'José', 'Production', 'TL', 'DAY', 'ACTIVE');
-- Korean names (as ADP would give them) keep the Korean letters in *_ko and the English
-- spelling in last_name/first_name: 9004 and 9013 automatic, 9018 typed by an administrator.
INSERT INTO seed_people (associate_id, last_name, first_name, last_name_ko, first_name_ko, department, role_code, shift_code, status) VALUES
    ('9004', 'Kim', 'Pumjil', '김', '품질', 'Quality', 'QUALITY', NULL, 'ACTIVE');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9005', 'Operator', 'Dev', 'Production', 'OPERATOR', 'DAY', 'ACTIVE');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9006', 'Former', 'Dev', 'Production', 'SV', 'NIGHT', 'TERMINATED');

-- Test operators: day and night shift; hire dates 2026-09..11 count as "new" for the
-- end-of-shift questionnaire (NEW_EMPLOYEE_DAYS) when rosters are around late Nov 2026.
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9010', 'García', 'Ana', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2026-10-20');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9011', 'Smith', 'John', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2025-03-14');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9012', 'Hernández', 'Luis', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2026-11-03');
INSERT INTO seed_people (associate_id, last_name, first_name, last_name_ko, first_name_ko, department, role_code, shift_code, status, hire_date) VALUES
    ('9013', 'Park', 'Minsu', '박', '민수', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2024-08-01');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9014', 'Johnson', 'Mary', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2023-01-09');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9015', 'López', 'Carmen', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2026-09-15');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9016', 'Williams', 'Robert', 'Production', 'OPERATOR', 'NIGHT', 'ACTIVE', DATE '2022-06-20');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9017', 'Martínez', 'Jorge', 'Production', 'OPERATOR', 'NIGHT', 'ACTIVE', DATE '2026-11-12');
INSERT INTO seed_people (associate_id, last_name, first_name, last_name_ko, first_name_ko, name_en_typed_yn, department, role_code, shift_code, status, hire_date) VALUES
    ('9018', 'Lee', 'Ji Eun', '이', '지은', 'Y', 'Production', 'OPERATOR', 'NIGHT', 'ACTIVE', DATE '2025-11-30');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9019', 'Brown', 'Linda', 'Production', 'OPERATOR', 'NIGHT', 'ACTIVE', DATE '2024-02-26');

-- Two more test TLs (day and night), both reporting to the dev SV 9002.
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9020', 'Ramírez', 'Sofía', 'Production', 'TL', 'DAY', 'ACTIVE', DATE '2021-04-12');
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9021', 'Davis', 'Michael', 'Production', 'TL', 'NIGHT', 'ACTIVE', DATE '2020-09-01');

-- A night-shift supervisor (the dev SV 9002 works days). Areas and their supervisors
-- are set by ADMIN on the Areas screen, not here.
INSERT INTO seed_people (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9022', 'Torres', 'Elena', 'Production', 'SV', 'NIGHT', 'ACTIVE', DATE '2019-05-06');

-- Into the real tables: the shared person (if AJIN Connect has not added them already),
-- ASPIRE's own row and the ASPIRE role.
INSERT INTO hr_common.employee (associate_id, last_name, first_name, last_name_ko, first_name_ko,
       name_en_typed_yn, department, hire_date, status)
SELECT s.associate_id, s.last_name, s.first_name, s.last_name_ko, s.first_name_ko,
       s.name_en_typed_yn, s.department, s.hire_date, s.status
FROM seed_people s
WHERE NOT EXISTS (SELECT 1 FROM hr_common.employee c WHERE c.associate_id = s.associate_id);
INSERT INTO aspire_employee (employee_id, shift_code)
SELECT c.employee_id, s.shift_code FROM seed_people s JOIN hr_common.employee c ON c.associate_id = s.associate_id;
INSERT INTO hr_common.employee_role (employee_id, app_code, role_code)
SELECT c.employee_id, 'ASPIRE', s.role_code FROM seed_people s JOIN hr_common.employee c ON c.associate_id = s.associate_id;
DROP TABLE seed_people;

-- The dev TLs report to the dev SV.
UPDATE aspire_employee SET supervisor_id = (SELECT employee_id FROM hr_common.employee WHERE associate_id = '9002')
 WHERE employee_id IN (SELECT employee_id FROM hr_common.employee WHERE associate_id IN ('9003', '9020', '9021'));

COMMIT;
