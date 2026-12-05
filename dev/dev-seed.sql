-- =====================================================================
-- LOCAL DEVELOPMENT ONLY: fake employees for trying ASPIRE on your PC.
-- Run by dev\setup-local.ps1 after db/NN_*.sql. NEVER run in production
-- (real employees come from the ADP import).
--
-- Passwords are set by dev\setup-local.ps1 (dev password, see that script).
-- =====================================================================

INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9001', 'Admin', 'Dev', 'Production', 'ADMIN', NULL, 'ACTIVE');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9002', 'Supervisor', 'Dev', 'Production', 'SV', 'DAY', 'ACTIVE');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9003', 'Lider', 'José', 'Production', 'TL', 'DAY', 'ACTIVE');
-- Korean names (as ADP would give them) keep the Korean letters in *_ko and the English
-- spelling in last_name/first_name: 9004 and 9013 automatic, 9018 typed by an administrator.
INSERT INTO employee (associate_id, last_name, first_name, last_name_ko, first_name_ko, department, role_code, shift_code, status) VALUES
    ('9004', 'Kim', 'Pumjil', '김', '품질', 'Quality', 'QUALITY', NULL, 'ACTIVE');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9005', 'Operator', 'Dev', 'Production', 'OPERATOR', 'DAY', 'ACTIVE');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status) VALUES
    ('9006', 'Former', 'Dev', 'Production', 'SV', 'NIGHT', 'TERMINATED');

-- Test operators: day and night shift; hire dates 2026-09..11 count as "new" for the
-- end-of-shift questionnaire (NEW_EMPLOYEE_DAYS) when rosters are around late Nov 2026.
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9010', 'García', 'Ana', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2026-10-20');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9011', 'Smith', 'John', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2025-03-14');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9012', 'Hernández', 'Luis', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2026-11-03');
INSERT INTO employee (associate_id, last_name, first_name, last_name_ko, first_name_ko, department, role_code, shift_code, status, hire_date) VALUES
    ('9013', 'Park', 'Minsu', '박', '민수', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2024-08-01');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9014', 'Johnson', 'Mary', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2023-01-09');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9015', 'López', 'Carmen', 'Production', 'OPERATOR', 'DAY', 'ACTIVE', DATE '2026-09-15');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9016', 'Williams', 'Robert', 'Production', 'OPERATOR', 'NIGHT', 'ACTIVE', DATE '2022-06-20');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9017', 'Martínez', 'Jorge', 'Production', 'OPERATOR', 'NIGHT', 'ACTIVE', DATE '2026-11-12');
INSERT INTO employee (associate_id, last_name, first_name, last_name_ko, first_name_ko, name_en_typed_yn, department, role_code, shift_code, status, hire_date) VALUES
    ('9018', 'Lee', 'Ji Eun', '이', '지은', 'Y', 'Production', 'OPERATOR', 'NIGHT', 'ACTIVE', DATE '2025-11-30');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9019', 'Brown', 'Linda', 'Production', 'OPERATOR', 'NIGHT', 'ACTIVE', DATE '2024-02-26');

-- Two more test TLs (day and night), both reporting to the dev SV 9002.
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9020', 'Ramírez', 'Sofía', 'Production', 'TL', 'DAY', 'ACTIVE', DATE '2021-04-12');
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9021', 'Davis', 'Michael', 'Production', 'TL', 'NIGHT', 'ACTIVE', DATE '2020-09-01');

-- A night-shift supervisor (the dev SV 9002 works days). Areas and their supervisors
-- are set by ADMIN on the Areas screen, not here.
INSERT INTO employee (associate_id, last_name, first_name, department, role_code, shift_code, status, hire_date) VALUES
    ('9022', 'Torres', 'Elena', 'Production', 'SV', 'NIGHT', 'ACTIVE', DATE '2019-05-06');

-- The dev TLs report to the dev SV.
UPDATE employee SET supervisor_id = (SELECT employee_id FROM employee WHERE associate_id = '9002')
 WHERE associate_id IN ('9003', '9020', '9021');

COMMIT;
