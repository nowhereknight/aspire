-- =====================================================================
-- Shared people tables: AJIN Connect (HR & GA portal) and ASPIRE
-- Target: MySQL 8.0+ (InnoDB, utf8mb4); local and tests: H2 in MySQL mode.
--
-- Both applications keep their own database (AJIN Connect: hrga, ASPIRE: aspire)
-- and share ONLY these two tables, in a third database hr_common
-- (owner decision 2026-12-19). Audit logs, settings and ADP import logs stay
-- separate in each application.
--
-- Run FIRST, before 01_... It is safe to run again (IF NOT EXISTS), so whichever
-- application is installed first creates the tables and the other one finds them.
-- The same file is kept in both projects: change them together.
--
--   hr_common.employee       one row per person: the details both apps share
--                            (names, department, hire date, status) and the
--                            ONE password both apps check (bcrypt).
--   hr_common.employee_role  roles per application: (person, app, role),
--                            e.g. (.., 'HRGA', 'HR_ADMIN'), (.., 'ASPIRE', 'ADMIN').
--                            Each application reads only its own rows.
--
-- Keys (decided "whatever is easiest for now", 2026-12-19; may change once
-- management decides how user IDs and passwords work):
--   employee_id  = a number, ASPIRE links to it.
--   associate_id = the ADP Associate ID, unique; AJIN Connect links to it
--                  (stored as 4 digits, padded with zeros, as the AJIN import does).
--
-- Each application keeps its own extra details in its own table (AJIN Connect:
-- hrga_employee in 02_...; ASPIRE: its own table).
--
-- CHANGE LOG
--   2026-12-19  First version.
--   2026-12-19  name_en_typed_yn moved here from ASPIRE's employee table: the names
--               are shared, so the rule that keeps a typed English spelling is too.
-- =====================================================================

-- MySQL: the same as CREATE DATABASE. IT may create it beforehand with
-- CHARACTER SET utf8mb4 (the MySQL 8 default) and grant both application users.
CREATE SCHEMA IF NOT EXISTS hr_common;

CREATE TABLE IF NOT EXISTS hr_common.employee (
    employee_id    BIGINT AUTO_INCREMENT PRIMARY KEY,
    associate_id   VARCHAR(20)  NOT NULL,          -- ADP Associate ID
    -- Names (one rule for both imports, ASPIRE's, owner 2026-11-30): first / last always in
    -- English letters. An ADP name in Korean letters is kept in *_ko, and the English
    -- spelling is the one a person typed (name_en_typed_yn = Y, kept while the Korean
    -- name stays the same) or else the automatic spelling (KoreanNames in both apps).
    first_name     VARCHAR(80)  NOT NULL,
    last_name      VARCHAR(80)  NOT NULL,
    first_name_ko  VARCHAR(80),                    -- NULL = ADP's name is in English letters
    last_name_ko   VARCHAR(80),
    name_en_typed_yn CHAR(1)    DEFAULT 'N' NOT NULL,
    status         VARCHAR(12)  NOT NULL,          -- from ADP; LEAVE is set by hand only
    department     VARCHAR(100),
    hire_date      DATE,
    password_hash  VARCHAR(100),                   -- bcrypt; never SSN digits
    created_at     DATETIME(6)  DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    updated_at     DATETIME(6)  DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    CONSTRAINT uq_common_employee_associate UNIQUE (associate_id),
    CONSTRAINT ck_common_employee_status CHECK (status IN ('ACTIVE', 'LEAVE', 'TERMINATED')),
    CONSTRAINT ck_common_employee_typed CHECK (name_en_typed_yn IN ('Y', 'N'))
);

CREATE TABLE IF NOT EXISTS hr_common.employee_role (
    employee_id  BIGINT      NOT NULL,
    app_code     VARCHAR(10) NOT NULL,             -- HRGA = AJIN Connect, ASPIRE
    role_code    VARCHAR(20) NOT NULL,
    PRIMARY KEY (employee_id, app_code, role_code),
    CONSTRAINT fk_common_role_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    -- Each application's own role names.
    CONSTRAINT ck_common_role_app CHECK (
        (app_code = 'HRGA'   AND role_code IN ('HR_ADMIN', 'MANAGER'))
     OR (app_code = 'ASPIRE' AND role_code IN ('OPERATOR', 'TL', 'SV', 'QUALITY', 'ADMIN', 'HR', 'TRAINING')))
);
