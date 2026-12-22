-- =====================================================================
-- ASPIRE: AJIN Staffing, Placement, Instruction, Records & Evaluation
-- 01_schema_and_seed.sql : all tables + reference data
--
-- Target: MySQL 8.0+ (InnoDB, utf8mb4); local and tests: H2 in MySQL mode.
-- No plant structure or employee data here: those come in through the
-- structure CSV import and the ADP employee import.
--
-- Text sizes are characters (MySQL VARCHAR(n) counts characters), so Korean
-- and Spanish accents fit. audit_log.details and adp_import.message are
-- English-only logs; the code still cuts them to a byte size.
--
-- CHANGE LOG (edit in place until the first production run, then use
-- new numbered migration scripts):
--   2026-12-21  roster_line_off (owner): on a roster of several main lines (roster group, e.g.
--               MQ4a RAIL ROOF + MVa RAIL ROOF + MVa SUNROOF) a line may not run that day;
--               its sections are then not checked. dev\migrate-local-2026-12-21c.sql.
--   2026-12-21  aspire_employee.position_id (ADP Position ID, unique): the clock-in report
--               ("Daily Attendance Total") has no Associate ID, so people are found by it.
--   2026-12-21  remember_token ("Remember me" sign-in for one day; hashes only).
--   2026-12-21  Setting ATTENDANCE_ABSENT_MINUTES (15) and attendance_mark.source AUTO: attendance
--               still pending 15 minutes after the shift start is marked absent by ASPIRE.
--   2026-12-19  Converted from Oracle to MySQL 8 (IT: production is MySQL), before
--               any production run: VARCHAR2(n CHAR) -> VARCHAR(n), NUMBER -> INT /
--               BIGINT / DECIMAL, identity -> BIGINT AUTO_INCREMENT, TIMESTAMP ->
--               DATETIME(6), BLOB -> LONGBLOB (a MySQL BLOB holds only 64 KB).
--   2026-12-19  People shared with AJIN Connect (owner): names, status, department,
--               hire date, password and role live in hr_common.employee /
--               hr_common.employee_role (db/00, the same file in both projects; role
--               app_code ASPIRE). ASPIRE's own details moved to aspire_employee (shift,
--               supervisor, home style and background, plain tint); every link points at
--               it. The view "employee" shows the old columns for reading; changes go
--               to the real tables (EmployeeDao only).
--   2026-12-19  One list of employees for both apps (owner): the view lists everyone in
--               hr_common.employee; an aspire_employee row is optional. Every link to a
--               person points at hr_common.employee (employee_id).
--   2026-11-20  First draft.
--   2026-11-20  Project named ASPIRE. Text columns sized in CHAR.
--               roster_assignment date/shift tied to its roster_day by a
--               composite foreign key. Checks added: REJECTED needs decider,
--               time and note; SUPERSEDED needs superseded_by_id.
--   2026-11-20  Name changed to "AJIN Skills Proficiency" (header only; no table changes).
--   2026-11-24  Org structure: employee.supervisor_id (the SV a TL reports to).
--               leader_line now holds TL lines only; a TL leads them on the
--               TL's own shift; an SV's scope is derived from their TLs.
--   2026-11-24  line.part_type and line_model (Model / Part type filters on
--               the structure screen; loaded by the structure import).
--   2026-11-24  Rotations and lunch relief: roster_assignment gets time slots
--               (slot_start/slot_end, minutes from shift start) and kind
--               REGULAR/COVER; the one-row-per-person-per-shift unique key is
--               replaced by the service's "no overlapping slots" rule. New
--               shift_break (placeholder lunch windows) and roster_break_run.
--               roster_assignment.station_id removed: rosters place people on
--               sections only (owner).
--   2026-11-24  shift_evaluation (end-of-shift questionnaire for new employees)
--               and setting NEW_EMPLOYEE_DAYS.
--   2026-11-24  Owner decisions: shift times confirmed; NEW_EMPLOYEE_DAYS = 90
--               (probation); assessments per section only (table
--               certification_station_check and setting REQUIRE_STATION_CHECKS
--               removed); critical is set per STATION (station.critical_yn) and
--               makes its section critical (section.critical_yn removed).
--   2026-11-30  Names in English letters on English/Spanish screens (owner):
--               employee.last_name/first_name always English letters;
--               last_name_ko/first_name_ko keep an ADP name in Korean letters;
--               name_en_typed_yn = ADMIN typed the English spelling.
--   2026-11-30  Areas (owner): area, line.area_id, area_supervisor. An SV's
--               lines now come from their areas (per shift), not from the TLs
--               who report to them (employee.supervisor_id = org chart only).
--   2026-11-30  Lunch windows confirmed by the owner (seed values only, no
--               table change): Day 10:30-11:15, Night 22:30-23:15.
--   2026-11-30  certification.rating_quality/_safety/_cycle/_standard (every
--               assessment rated, owner) and setting ROSTER_CONFIRM_MINUTES (30:
--               rosters confirmed within the first 30 minutes of the shift).
--               Existing local databases: dev\migrate-local-2026-11-30.sql.
--   2026-11-30  Rosters start by themselves at each shift start (owner):
--               roster_day.created_by and roster_assignment.updated_by may be
--               blank (= ASPIRE). Existing local databases:
--               dev\migrate-local-2026-11-30b.sql.
--   2026-12-01  station.buffing_yn, welding_yn, taping_yn, descriptor (kinds of work
--               tag their section, owner); section.min_qualified default 3.
--               Existing local databases: dev\migrate-local-2026-12-01.sql.
--   2026-12-01  Buffing, welding/inspecting and taping/inspection/grinding stations are always critical (check
--               ck_station_buff_weld_critical); station.critical_reason for any other
--               critical station. Existing local databases: dev\migrate-local-2026-12-01b.sql.
--   2026-12-01  station.co2_yn "Is there CO2 weld inspection?" (also always critical).
--               Existing local databases: dev\migrate-local-2026-12-01c.sql.
--   2026-12-01  layout_image and layout_spot (line layouts and plant map, owner).
--               Existing local databases: dev\migrate-local-2026-12-01d.sql.
--   2026-12-01  Area pictures replace the plant map: layout_image.area_id,
--               area.layout_from_area_id (owner). dev\migrate-local-2026-12-01e.sql.
--   2026-12-01  layout_spot.points: a box can be a polygon (L-shaped lines, owner).
--               dev\migrate-local-2026-12-01f.sql.
--   2026-12-01  Signatures (owner): signature (a drawn signature, PNG) and
--               certification.tl_signature_id / sv_signature_id: the TL signs the
--               assessment, the SV signs the approval; one signature may be used
--               for a bundle of certifications. dev\migrate-local-2026-12-01g.sql.
--   2026-12-02  line.layout_from_line_id: a line (or subline) can use another line's
--               layout picture; the stations of both are marked on it (owner).
--               dev\migrate-local-2026-12-02.sql.
--   2026-12-02  layout_marker: autoloader symbols (pallets in and out at one place) on
--               line pictures, for information only (owner). dev\migrate-local-2026-12-02b.sql,
--               then -02c.sql (one kind AUTOLOADER instead of separate in / out),
--               then -02d.sql (a rectangle: w_pct, h_pct; x/y = its left/top).
--   2026-12-03  ALLOW_SELF_APPROVAL seeded 'Y' (owner: an SV may approve an assessment
--               they recorded). Seed value only. dev\migrate-local-2026-12-03.sql.
--   2026-12-03  Phase 7 (owner): line.crew_with_line_id (main lines sharing one crew have
--               one roster) and roster_day status NOT_RUN (line not running that day).
--               dev\migrate-local-2026-12-03b.sql.
--   2026-12-03  Shared rosters, one tab per line (owner): roster_crew_plan (each person's
--               place on each line). dev\migrate-local-2026-12-03c.sql.
--   2026-12-03  Phase 8, overtime (owner): overtime_need (sections that need people to
--               stay into the next shift), overtime_swap (next-shift person swapped in when
--               nobody certified can stay); roster_assignment.source OVERTIME and SWAP.
--               dev\migrate-local-2026-12-03d.sql.
--   2026-12-03  section.max_people (owner): one person per section on a roster; ADMIN may
--               allow a second ("+ Add second person"). dev\migrate-local-2026-12-03e.sql.
--   2026-12-03  Phase 10, versatility ranking (owner: O counts more than U): setting
--               VERSATILITY_O_PERCENT (150 = an O counts 1.5 sections). dev\migrate-local-2026-12-03f.sql.
--   2026-12-03  Versatility ranking (owner): L and I count too: VERSATILITY_L_PERCENT (50)
--               and VERSATILITY_I_PERCENT (25). dev\migrate-local-2026-12-03g.sql.
--   2026-12-04  Forklift drivers (owner): forklift_driver (the pool), line_driver (one
--               driver per main line + shift), roster_driver (who drove for a line on a
--               roster). dev\migrate-local-2026-12-04.sql.
--   2026-12-04  employee.home_style (owner): the home page style a person picked stays
--               at their next sign-in. dev\migrate-local-2026-12-04b.sql.
--   2026-12-04  Shared crews removed (owner): every line has its own roster again; a person
--               may be on several line rosters of a shift. roster_stop: a line stopped from
--               a time (and restarted) is not checked meanwhile. line.crew_with_line_id and
--               roster_crew_plan stay (history; no longer set). dev\migrate-local-2026-12-04c.sql.
--   2026-12-04  section.optional_yn (owner): an optional section may be left empty on a
--               roster (no alarm, not counted, no block on confirm); ADMIN, never critical.
--               dev\migrate-local-2026-12-04d.sql.
--   2026-12-05  attendance_mark (owner): attendance list marks for people of the shift on
--               no roster yet. dev\migrate-local-2026-12-05.sql.
--   2026-12-05  Phase 11 (owner): plant_day_off (holidays / shutdowns), line_run_plan
--               (lines planned to run on a day off), planned_absence (late, leave early,
--               out and back, whole days). dev\migrate-local-2026-12-05b.sql.
--   2026-12-05  Planned absences (owner): planned_absence.reason_code (doctor's appointment,
--               immigration appointment, personal, other = note required); setting
--               ABSENCE_SLOT_HOURS (4: late / early / out times only every 4 h from the shift
--               start). dev\migrate-local-2026-12-05c.sql.
--   2026-12-05  Warnings and trainings (owner): roles HR and TRAINING (Training Manager);
--               warning (disciplinary / negligence / attendance; fixed ladder verbal -> 1st ->
--               2nd -> 3rd -> termination; served by the SV, worker signs or refuses);
--               setting WARNING_COUNT_MONTHS; adp_import kind WARNINGS (HR attendance CSV);
--               training (types made by the Training Manager), training_cert,
--               station_training (trainings a station needs). dev\migrate-local-2026-12-05d.sql.
--   2026-12-05  New hires (owner): hire_followup (30 / 60 / 90-day follow-ups: supervisor and
--               a team leader who worked with them, each comment + rating + signature),
--               hire_training (new-hire training sessions), hire_training_attendee,
--               hire_training_file (attendance list / test results PDFs).
--               dev\migrate-local-2026-12-05e.sql.
--   2026-12-07  Plant calendar per shift (owner): plant_day_off gets shift_code (part of the key:
--               one shift can be cancelled alone, e.g. severe weather) and reason_code (HOLIDAY,
--               SHUTDOWN, WEATHER, OUTAGE, OTHER; reason = the note). dev\migrate-local-2026-12-07.sql.
--   2026-12-07  Name changed to "AJIN Staffing, Placement, Instruction, Records & Evaluation"
--               (owner; header only, no table changes).
--   2026-12-10  Attendance = ONE mark per person per day (owner): attendance_mark holds every
--               person's mark (present / absent in the plant), with source MANUAL or PUNCH.
--               roster_assignment.attendance PRESENT now means "allocated" (working on that
--               line then); ABSENT + MANUAL = working on another line then ("Missing").
--               dev\migrate-local-2026-12-10.sql.
--   2026-12-10  Setting ROSTER_MIN_START_PERCENT (50): a line may be started with at least
--               this share of its spots covered (owner). dev\migrate-local-2026-12-10b.sql.
--   2026-12-10  line_part_video: the spinning 3D video of the part a main line makes (owner;
--               shown on the roster over the layout). dev\migrate-local-2026-12-10c.sql.
--   2026-12-10  line_part_video: sublines may have one too, and a still picture (PNG / JPEG) instead
--               of a video (owner): content_type. dev\migrate-local-2026-12-10d.sql.
--   2026-12-10  employee.home_background (owner): the home page background a person picked
--               ('0' plain, '1'-'3' picture styles). dev\migrate-local-2026-12-10e.sql.
--   2026-12-10  home_background also '4'-'6' = gradients (owner). dev\migrate-local-2026-12-10f.sql.
--   2026-12-10  home_background also '7'-'8' = magic hour gradients; plain ('0') no longer offered. dev\migrate-local-2026-12-10g.sql.
--   2026-12-10  home_background also '9' = Sky glass. dev\migrate-local-2026-12-10h.sql.
--   2026-12-11  Quality defects (owner): quality_defect, quality_defect_line, quality_occurrence
--               (the first time + each recurrence), quality_picture, quality_leader_sign (TL / SV
--               of each line and shift), quality_worker_sign (team members' drawn signatures).
--               Then (owner): category + type lists instead of a title, section / station, where found,
--               possible root cause; discard a report or a recurrence, remove a picture (all kept).
--               dev\migrate-local-2026-12-11.sql.
--   2026-12-11  quality_defect.critical_yn (owner): later roster additions sign critical defects too.
--               dev\migrate-local-2026-12-11c.sql.
--   2026-12-11  Floor trainings (owner): quality_defect.kind_code QUALITY / GENERAL + title; category, type,
--               found_at and root_cause nullable (GENERAL has none). dev\migrate-local-2026-12-11e.sql.
--   2026-12-11  employee.plain_tint (owner): page colour of the Plain look. dev\migrate-local-2026-12-11d.sql.
-- =====================================================================


-- ---------------------------------------------------------------------
-- Settings (read through the Settings class; ADMIN can edit on screen)
-- ---------------------------------------------------------------------
CREATE TABLE app_setting (
    setting_key    VARCHAR(50)   NOT NULL,
    setting_value  VARCHAR(200)  NOT NULL,
    description    VARCHAR(400),
    updated_at     DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_app_setting PRIMARY KEY (setting_key)
);


-- ---------------------------------------------------------------------
-- Shifts. Times are 'HH24:MI' text, local plant time. Day 06:30-18:30 and
-- Night 18:30-06:30 (confirmed by the owner, 2026-11-24).
-- ---------------------------------------------------------------------
CREATE TABLE shift (
    shift_code   VARCHAR(10)   NOT NULL,
    name_en      VARCHAR(50)   NOT NULL,
    name_es      VARCHAR(50)   NOT NULL,
    name_ko      VARCHAR(50)   NOT NULL,
    start_time   VARCHAR(5)    NOT NULL,
    end_time     VARCHAR(5)    NOT NULL,
    active_yn    CHAR(1)        DEFAULT 'Y' NOT NULL,
    CONSTRAINT pk_shift PRIMARY KEY (shift_code),
    CONSTRAINT ck_shift_active CHECK (active_yn IN ('Y','N'))
);


-- ---------------------------------------------------------------------
-- Plant structure: line (optional parent for sublines) -> section -> station
-- Line codes are unique plant-wide (sublines included), so the structure
-- import can find a parent line by its code alone.
-- Nothing is deleted; active_yn = 'N' instead.
-- ---------------------------------------------------------------------

-- Areas: groups of lines by physical location (owner, 2026-11-30). Each area has a
-- supervisor per shift (area_supervisor); a supervisor manages the lines of their areas.
-- Created and named by ADMIN on screen.
CREATE TABLE area (
    area_id         BIGINT AUTO_INCREMENT,
    name            VARCHAR(80)   NOT NULL,
    active_yn       CHAR(1)        DEFAULT 'Y' NOT NULL,
    created_at      DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    layout_from_area_id BIGINT,                 -- uses this area's layout picture (same building); NULL = own
    CONSTRAINT pk_area PRIMARY KEY (area_id),
    CONSTRAINT uq_area_name UNIQUE (name),
    CONSTRAINT fk_area_layout_from FOREIGN KEY (layout_from_area_id) REFERENCES area (area_id),
    CONSTRAINT ck_area_active CHECK (active_yn IN ('Y','N'))
);

CREATE TABLE line (
    line_id         BIGINT AUTO_INCREMENT,
    line_code       VARCHAR(30)   NOT NULL,
    name            VARCHAR(100)  NOT NULL,
    parent_line_id  BIGINT,
    sort_order      INT      DEFAULT 0 NOT NULL,
    part_type       VARCHAR(30),                   -- main lines only (F.APR, DASH, FLR ...); sublines inherit
    area_id         BIGINT,                          -- NULL: a subline follows the line above; a main line has none
    active_yn       CHAR(1)        DEFAULT 'Y' NOT NULL,
    created_at      DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    layout_from_line_id BIGINT,                      -- uses this line's layout picture (same floor space); NULL = own
    crew_with_line_id BIGINT,                        -- main lines only: shares its crew with this main line
                                                         -- (one roster for both, kept under that line); NULL = own crew
    CONSTRAINT pk_line PRIMARY KEY (line_id),
    CONSTRAINT uq_line_code UNIQUE (line_code),
    CONSTRAINT fk_line_parent FOREIGN KEY (parent_line_id) REFERENCES line (line_id),
    CONSTRAINT fk_line_area FOREIGN KEY (area_id) REFERENCES area (area_id),
    CONSTRAINT fk_line_layout_from FOREIGN KEY (layout_from_line_id) REFERENCES line (line_id),
    CONSTRAINT fk_line_crew_with FOREIGN KEY (crew_with_line_id) REFERENCES line (line_id),
    CONSTRAINT ck_line_active CHECK (active_yn IN ('Y','N'))
);

-- Vehicle models a line builds parts for (a line can build for several).
-- A subline with no rows here uses its parent line's models.
CREATE TABLE line_model (
    line_id      BIGINT          NOT NULL,
    model        VARCHAR(30)   NOT NULL,
    CONSTRAINT pk_line_model PRIMARY KEY (line_id, model),
    CONSTRAINT fk_line_model_line FOREIGN KEY (line_id) REFERENCES line (line_id)
);

CREATE TABLE section (
    section_id     BIGINT AUTO_INCREMENT,
    line_id        BIGINT     NOT NULL,
    section_code   VARCHAR(30)   NOT NULL,
    name           VARCHAR(100)  NOT NULL,
    -- No critical flag here: a section is critical when any of its active stations
    -- is (owner, 2026-11-24). The minimum of qualified people is per section.
    min_qualified  INT      DEFAULT 3 NOT NULL,   -- per shift; set by ADMIN (default 3, owner 2026-12-01)
    sort_order     INT      DEFAULT 0 NOT NULL,
    -- People on the section at the same time on a roster (owner, 2026-12-03): one;
    -- ADMIN may allow a second person on the few sections that need it.
    max_people     INT      DEFAULT 1 NOT NULL,
    -- Optional (owner, 2026-12-04): may be left empty on a roster; never a critical section.
    optional_yn    CHAR(1)        DEFAULT 'N' NOT NULL,
    active_yn      CHAR(1)        DEFAULT 'Y' NOT NULL,
    created_at     DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_section PRIMARY KEY (section_id),
    CONSTRAINT ck_section_maxp CHECK (max_people IN (1, 2)),
    CONSTRAINT ck_section_optional CHECK (optional_yn IN ('Y','N')),
    CONSTRAINT uq_section_code UNIQUE (line_id, section_code),
    CONSTRAINT fk_section_line FOREIGN KEY (line_id) REFERENCES line (line_id),
    CONSTRAINT ck_section_minq CHECK (min_qualified >= 0),
    CONSTRAINT ck_section_active CHECK (active_yn IN ('Y','N'))
);

CREATE TABLE station (
    station_id    BIGINT AUTO_INCREMENT,
    section_id    BIGINT     NOT NULL,
    station_code  VARCHAR(30)   NOT NULL,
    name          VARCHAR(100)  NOT NULL,
    critical_yn   CHAR(1)        DEFAULT 'N' NOT NULL,   -- set by ADMIN; makes its section critical
    -- Kinds of work (owner, 2026-12-01; set by ADMIN). Like critical, one active station
    -- of a kind tags its whole section with it.
    buffing_yn    CHAR(1)        DEFAULT 'N' NOT NULL,   -- buffing station
    welding_yn    CHAR(1)        DEFAULT 'N' NOT NULL,   -- welding / inspecting station
    taping_yn     CHAR(1)        DEFAULT 'N' NOT NULL,   -- taping / inspection / grinding station
    co2_yn        CHAR(1)        DEFAULT 'N' NOT NULL,   -- there is CO2 weld inspection (owner, 2026-12-01)
    descriptor    VARCHAR(200),                    -- free description, set by ADMIN
    -- Buffing, welding/inspecting and taping/inspection/grinding stations are always
    -- critical (owner, 2026-12-01); any OTHER critical station needs a reason, kept here.
    critical_reason VARCHAR(200),
    sort_order    INT      DEFAULT 0 NOT NULL,
    active_yn     CHAR(1)        DEFAULT 'Y' NOT NULL,
    created_at    DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_station PRIMARY KEY (station_id),
    CONSTRAINT uq_station_code UNIQUE (section_id, station_code),
    CONSTRAINT fk_station_section FOREIGN KEY (section_id) REFERENCES section (section_id),
    CONSTRAINT ck_station_critical CHECK (critical_yn IN ('Y','N')),
    CONSTRAINT ck_station_kinds CHECK (buffing_yn IN ('Y','N') AND welding_yn IN ('Y','N')
        AND taping_yn IN ('Y','N') AND co2_yn IN ('Y','N')),
    CONSTRAINT ck_station_buff_weld_critical CHECK (critical_yn = 'Y'
        OR (buffing_yn = 'N' AND welding_yn = 'N' AND taping_yn = 'N' AND co2_yn = 'N')),
    CONSTRAINT ck_station_active CHECK (active_yn IN ('Y','N'))
);


-- ---------------------------------------------------------------------
-- Employees (from the ADP employee import). Role and shift set in the app.
-- No SSN, no birth date: this app does not need them.
--
-- Shared with AJIN Connect (2026-12-19): the person (names, status, department,
-- hire date, password) is hr_common.employee, the role hr_common.employee_role
-- (app_code ASPIRE, one row per person; roles OPERATOR, TL, SV, QUALITY, ADMIN,
-- HR, TRAINING). ONE list of employees for both apps (owner, 2026-12-19): everyone in
-- hr_common.employee is an ASPIRE employee. A row here is optional; it is added when
-- ASPIRE first keeps something about the person (import, shift, look...). Every link to
-- a person points at hr_common.employee (employee_id).
-- ---------------------------------------------------------------------
CREATE TABLE aspire_employee (
    employee_id     BIGINT        NOT NULL,        -- = hr_common.employee.employee_id
    shift_code      VARCHAR(10),
    supervisor_id   BIGINT,                          -- TL only: the SV they report to
    home_style      CHAR(1),                             -- home page style picked last (1-3); NULL = default
    home_background CHAR(1),                             -- home background picked last: 1-3 picture styles, 4-8 gradients, 9 Sky glass (0 = Plain look); NULL = default
    plain_tint      VARCHAR(10),                   -- page colour of the Plain look (WHITE, CLOUD, SKY, LAVENDER, SAGE, SAND); NULL = WHITE
    position_id     VARCHAR(20),                   -- ADP Position ID (e.g. HK0000072), from the employee import; the clock-in report names people by it
    created_at      DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    updated_at      DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_aspire_employee PRIMARY KEY (employee_id),
    CONSTRAINT fk_aspire_employee_common FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_employee_shift FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_employee_supervisor FOREIGN KEY (supervisor_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_employee_home_style CHECK (home_style IN ('1','2','3')),
    CONSTRAINT ck_employee_home_bg CHECK (home_background IN ('0','1','2','3','4','5','6','7','8','9')),
    CONSTRAINT ck_employee_plain_tint CHECK (plain_tint IN ('WHITE','CLOUD','SKY','LAVENDER','SAGE','SAND')),
    CONSTRAINT uq_aspire_employee_position UNIQUE (position_id)
);

-- The old employee columns, for reading only (a view cannot be written to: every
-- change goes to the real tables, in EmployeeDao). No ASPIRE role row = OPERATOR.
CREATE VIEW employee AS
SELECT c.employee_id,
       c.associate_id,                           -- ADP Associate ID, padded to 4
       c.last_name,                              -- always in English letters
       c.first_name,
       c.last_name_ko,                           -- ADP name in Korean letters, if it was
       c.first_name_ko,
       c.name_en_typed_yn,                       -- Y = the English spelling was typed
       c.department,
       c.hire_date,
       c.status,                                 -- ACTIVE, LEAVE (AJIN Connect only), TERMINATED
       a.shift_code,
       COALESCE((SELECT MIN(r.role_code) FROM hr_common.employee_role r
                 WHERE r.employee_id = c.employee_id AND r.app_code = 'ASPIRE'), 'OPERATOR') AS role_code,
       c.password_hash,                          -- bcrypt, the ONE password shared with AJIN Connect
       a.supervisor_id,
       a.home_style,
       a.home_background,
       a.plain_tint,
       COALESCE(a.created_at, c.created_at) AS created_at,
       COALESCE(a.updated_at, c.updated_at) AS updated_at
FROM hr_common.employee c
LEFT JOIN aspire_employee a ON a.employee_id = c.employee_id;

-- Which lines a TL leads, on the TL's own shift (employee.shift_code).
-- Only TLs have rows. (employee.supervisor_id is the org chart only; an SV's lines
-- come from their areas, see area_supervisor.)
CREATE TABLE leader_line (
    employee_id  BIGINT  NOT NULL,
    line_id      BIGINT  NOT NULL,
    CONSTRAINT pk_leader_line PRIMARY KEY (employee_id, line_id),
    CONSTRAINT fk_leader_line_emp FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_leader_line_line FOREIGN KEY (line_id) REFERENCES line (line_id)
);

-- The supervisor of each area on each shift (an SV of that shift; one per area + shift).
-- An SV's scope = every line in their areas (a line's area: its own, else the line
-- above's), on that shift. Worked out, never stored per line.
CREATE TABLE area_supervisor (
    area_id      BIGINT         NOT NULL,
    shift_code   VARCHAR(10)  NOT NULL,
    employee_id  BIGINT         NOT NULL,
    CONSTRAINT pk_area_supervisor PRIMARY KEY (area_id, shift_code),
    CONSTRAINT fk_area_sv_area FOREIGN KEY (area_id) REFERENCES area (area_id),
    CONSTRAINT fk_area_sv_shift FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_area_sv_emp FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id)
);


-- ---------------------------------------------------------------------
-- Reference data for certifications
-- ---------------------------------------------------------------------
CREATE TABLE skill_level (
    level_code      CHAR(1)        NOT NULL,
    level_rank      INT      NOT NULL,
    name_en         VARCHAR(80)   NOT NULL,
    name_es         VARCHAR(80)   NOT NULL,
    name_ko         VARCHAR(80)   NOT NULL,
    qualified_yn    CHAR(1)        NOT NULL,   -- counts as qualified for coverage
    CONSTRAINT pk_skill_level PRIMARY KEY (level_code),
    CONSTRAINT uq_skill_level_rank UNIQUE (level_rank),
    CONSTRAINT ck_skill_level_q CHECK (qualified_yn IN ('Y','N'))
);

CREATE TABLE void_reason (
    reason_code     VARCHAR(30)   NOT NULL,
    name_en         VARCHAR(80)   NOT NULL,
    name_es         VARCHAR(80)   NOT NULL,
    name_ko         VARCHAR(80)   NOT NULL,
    note_required_yn CHAR(1)       DEFAULT 'N' NOT NULL,
    sort_order      INT      DEFAULT 0 NOT NULL,
    active_yn       CHAR(1)        DEFAULT 'Y' NOT NULL,
    CONSTRAINT pk_void_reason PRIMARY KEY (reason_code),
    CONSTRAINT ck_void_reason_note CHECK (note_required_yn IN ('Y','N')),
    CONSTRAINT ck_void_reason_active CHECK (active_yn IN ('Y','N'))
);


-- ---------------------------------------------------------------------
-- Signatures (owner, 2026-12-01): a signature drawn on screen by finger or
-- mouse (PNG). The TL signs each assessment and the SV each approval
-- (certification.tl_signature_id / sv_signature_id). One signature can be
-- used for a whole bundle (several workers assessed or approved together),
-- so it is stored once here, never copied. Never deleted.
-- ---------------------------------------------------------------------
CREATE TABLE signature (
    signature_id   BIGINT AUTO_INCREMENT,
    employee_id    BIGINT     NOT NULL,     -- who signed
    signed_at      DATETIME(6)      NOT NULL,
    image_png      LONGBLOB           NOT NULL,     -- checked PNG, at most 300 KB
    CONSTRAINT pk_signature PRIMARY KEY (signature_id),
    CONSTRAINT fk_signature_emp FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id)
);


-- ---------------------------------------------------------------------
-- Certifications: one row per assessment. History is never deleted.
-- Rules (service layer): at most one PENDING and one ACTIVE per
-- employee + section; status changes guarded with WHERE status = ?.
-- The service locks the employee row (SELECT ... FOR UPDATE) while it
-- checks and saves, so two people cannot slip past the rule at once.
-- "Expired" = ACTIVE with expires_on < today (not a stored status).
-- ---------------------------------------------------------------------
CREATE TABLE certification (
    cert_id            BIGINT AUTO_INCREMENT,
    employee_id        BIGINT     NOT NULL,
    section_id         BIGINT     NOT NULL,
    level_code         CHAR(1)        NOT NULL,
    status             VARCHAR(12)   DEFAULT 'PENDING' NOT NULL,
    assessed_by        BIGINT     NOT NULL,
    assessed_at        DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    assessment_note    VARCHAR(1000),
    -- How the worker did, rated by the assessor (owner, 2026-11-30: on every
    -- assessment): GOOD / OK / NEEDS_WORK. Blank only on rows made before that.
    rating_quality     VARCHAR(10),
    rating_safety      VARCHAR(10),
    rating_cycle       VARCHAR(10),
    rating_standard    VARCHAR(10),
    decided_by         BIGINT,                 -- SV who approved or rejected
    decided_at         DATETIME(6),
    decision_note      VARCHAR(1000),        -- required on reject
    approved_on        DATE,
    expires_on         DATE,
    voided_by          BIGINT,
    voided_at          DATETIME(6),
    void_reason_code   VARCHAR(30),
    void_note          VARCHAR(1000),
    superseded_by_id   BIGINT,
    -- Signatures (owner, 2026-12-01): the worker's TL signs the assessment (when
    -- recording it, or later if an SV recorded it); the SV signs the approval.
    -- Blank on rows made before signatures were required.
    tl_signature_id    BIGINT,
    sv_signature_id    BIGINT,
    CONSTRAINT pk_certification PRIMARY KEY (cert_id),
    CONSTRAINT fk_cert_tl_sign  FOREIGN KEY (tl_signature_id) REFERENCES signature (signature_id),
    CONSTRAINT fk_cert_sv_sign  FOREIGN KEY (sv_signature_id) REFERENCES signature (signature_id),
    CONSTRAINT fk_cert_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_cert_section  FOREIGN KEY (section_id)  REFERENCES section (section_id),
    CONSTRAINT fk_cert_level    FOREIGN KEY (level_code)  REFERENCES skill_level (level_code),
    CONSTRAINT fk_cert_assessor FOREIGN KEY (assessed_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_cert_decider  FOREIGN KEY (decided_by)  REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_cert_voider   FOREIGN KEY (voided_by)   REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_cert_void_rsn FOREIGN KEY (void_reason_code) REFERENCES void_reason (reason_code),
    CONSTRAINT fk_cert_supersed FOREIGN KEY (superseded_by_id) REFERENCES certification (cert_id),
    CONSTRAINT ck_cert_status CHECK (status IN ('PENDING','ACTIVE','REJECTED','VOIDED','SUPERSEDED')),
    CONSTRAINT ck_cert_active_dates CHECK (
        status NOT IN ('ACTIVE','VOIDED','SUPERSEDED')
        OR (approved_on IS NOT NULL AND expires_on IS NOT NULL)),
    CONSTRAINT ck_cert_void CHECK (
        status <> 'VOIDED' OR (voided_by IS NOT NULL AND void_reason_code IS NOT NULL)),
    CONSTRAINT ck_cert_reject CHECK (
        status <> 'REJECTED'
        OR (decided_by IS NOT NULL AND decided_at IS NOT NULL AND decision_note IS NOT NULL)),
    CONSTRAINT ck_cert_supersede CHECK (
        status <> 'SUPERSEDED' OR superseded_by_id IS NOT NULL),
    CONSTRAINT ck_cert_ratings CHECK (
        (rating_quality IS NULL OR rating_quality IN ('GOOD','OK','NEEDS_WORK'))
        AND (rating_safety IS NULL OR rating_safety IN ('GOOD','OK','NEEDS_WORK'))
        AND (rating_cycle IS NULL OR rating_cycle IN ('GOOD','OK','NEEDS_WORK'))
        AND (rating_standard IS NULL OR rating_standard IN ('GOOD','OK','NEEDS_WORK')))
);

CREATE INDEX ix_cert_emp_section ON certification (employee_id, section_id, status);
CREATE INDEX ix_cert_section_status ON certification (section_id, status);
CREATE INDEX ix_cert_expires ON certification (status, expires_on);

-- (No per-station checks: assessments are per section, owner 2026-11-24.)


-- ---------------------------------------------------------------------
-- Daily roster: who worked where (one roster per date + shift + line)
-- ---------------------------------------------------------------------
CREATE TABLE roster_day (
    roster_id     BIGINT AUTO_INCREMENT,
    work_date     DATE           NOT NULL,
    shift_code    VARCHAR(10)   NOT NULL,
    line_id       BIGINT     NOT NULL,
    status        VARCHAR(10)   DEFAULT 'DRAFT' NOT NULL,
    created_by    BIGINT,                 -- blank = started by ASPIRE at the shift start
    created_at    DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    confirmed_by  BIGINT,
    confirmed_at  DATETIME(6),
    CONSTRAINT pk_roster_day PRIMARY KEY (roster_id),
    CONSTRAINT uq_roster_day UNIQUE (work_date, shift_code, line_id),
    -- Lets roster_assignment point at (roster, date, shift) together.
    CONSTRAINT uq_roster_day_key UNIQUE (roster_id, work_date, shift_code),
    CONSTRAINT fk_roster_shift FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_roster_line  FOREIGN KEY (line_id) REFERENCES line (line_id),
    CONSTRAINT fk_roster_creator FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_roster_confirmer FOREIGN KEY (confirmed_by) REFERENCES hr_common.employee (employee_id),
    -- NOT_RUN = the line does not run that date + shift (nobody on it; not late, not checked).
    CONSTRAINT ck_roster_status CHECK (status IN ('DRAFT','CONFIRMED','NOT_RUN'))
);

-- One row = one person on one SECTION (rosters never pick a station: a section's
-- stations are fixed by the plant structure) for a TIME SLOT of the
-- shift: slot_start / slot_end are minutes from the shift's start time (so a night
-- shift crossing midnight is simple). A whole shift = 0 to the shift's length.
-- Rotations are several rows for the same person (or the same place) one after
-- the other. kind REGULAR = the line's own crew; COVER = someone from another line
-- working here during a break window (lunch relief) while their own line is stopped.
-- Rule (service, employee row locked): a person's REGULAR slots never overlap each
-- other, nor do their COVER slots. A COVER slot may overlap a REGULAR one (the person
-- is on break from their own line).
-- work_date and shift_code are copied from roster_day; the composite foreign key
-- fk_ra_roster makes sure the copies always match their roster_day.
-- attendance (owner, 2026-12-10): the person's attendance is attendance_mark (one per day);
-- here PRESENT = allocated (working on this line for this slot, set when the roster is
-- confirmed or the person is put to work here), ABSENT + MANUAL = working on another line
-- then ("Missing" here), ABSENT + NONE = not allocated. Lunch cover, overtime and swap slots
-- are placed PRESENT.
CREATE TABLE roster_assignment (
    assignment_id   BIGINT AUTO_INCREMENT,
    roster_id       BIGINT     NOT NULL,
    work_date       DATE           NOT NULL,
    shift_code      VARCHAR(10)   NOT NULL,
    employee_id     BIGINT     NOT NULL,
    section_id      BIGINT     NOT NULL,
    slot_start      INT      DEFAULT 0 NOT NULL,             -- minutes from shift start
    slot_end        INT      NOT NULL,                       -- minutes from shift start
    kind            VARCHAR(10)   DEFAULT 'REGULAR' NOT NULL, -- REGULAR / COVER
    attendance      VARCHAR(10)   DEFAULT 'UNKNOWN' NOT NULL,
    attendance_src  VARCHAR(10)   DEFAULT 'NONE' NOT NULL,   -- NONE / PUNCH / MANUAL
    source          VARCHAR(10)   DEFAULT 'MANUAL' NOT NULL, -- COPIED / MANUAL / ROTATION / COVER / OVERTIME / SWAP
    updated_by      BIGINT,                -- blank = copied by ASPIRE at the shift start
    updated_at      DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_roster_assignment PRIMARY KEY (assignment_id),
    CONSTRAINT fk_ra_roster   FOREIGN KEY (roster_id, work_date, shift_code)
        REFERENCES roster_day (roster_id, work_date, shift_code),
    CONSTRAINT fk_ra_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_ra_section  FOREIGN KEY (section_id)  REFERENCES section (section_id),
    CONSTRAINT fk_ra_updater  FOREIGN KEY (updated_by)  REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_ra_slot CHECK (slot_start >= 0 AND slot_end > slot_start),
    CONSTRAINT ck_ra_kind CHECK (kind IN ('REGULAR','COVER')),
    CONSTRAINT ck_ra_attendance CHECK (attendance IN ('PRESENT','ABSENT','UNKNOWN')),
    CONSTRAINT ck_ra_att_src CHECK (attendance_src IN ('NONE','PUNCH','MANUAL')),
    CONSTRAINT ck_ra_source CHECK (source IN ('COPIED','MANUAL','ROTATION','COVER','OVERTIME','SWAP'))
);

CREATE INDEX ix_ra_roster ON roster_assignment (roster_id);
CREATE INDEX ix_ra_emp_day ON roster_assignment (work_date, shift_code, employee_id);
CREATE INDEX ix_ra_emp_section ON roster_assignment (employee_id, section_id, work_date);

-- Break windows per shift (lunch etc.), set by ADMIN. During a break the crew of a
-- line is on break; a line that keeps running is staffed with COVER people.
-- Times 'HH24:MI', local plant time. PLACEHOLDERS seeded below (still open).
CREATE TABLE shift_break (
    break_id     BIGINT AUTO_INCREMENT,
    shift_code   VARCHAR(10)   NOT NULL,
    name_en      VARCHAR(50)   NOT NULL,
    name_es      VARCHAR(50)   NOT NULL,
    name_ko      VARCHAR(50)   NOT NULL,
    start_time   VARCHAR(5)    NOT NULL,
    end_time     VARCHAR(5)    NOT NULL,
    active_yn    CHAR(1)        DEFAULT 'Y' NOT NULL,
    CONSTRAINT pk_shift_break PRIMARY KEY (break_id),
    CONSTRAINT fk_shift_break_shift FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT ck_shift_break_active CHECK (active_yn IN ('Y','N'))
);

-- End-of-shift questionnaire for NEW employees (hired within NEW_EMPLOYEE_DAYS and
-- not yet U/O on the section) on each section they worked that shift. One per roster +
-- employee + section. FIRST (no earlier questionnaire on that section): ratings + the
-- TL's ILUO grade (level_code). FOLLOWUP: MOVE_UP (level_code = next level) or STAY
-- (level_code = current level). A grade or MOVE_UP records a normal PENDING
-- assessment (cert_id) for the SV to approve.
CREATE TABLE shift_evaluation (
    eval_id          BIGINT AUTO_INCREMENT,
    roster_id        BIGINT     NOT NULL,
    employee_id      BIGINT     NOT NULL,
    section_id       BIGINT     NOT NULL,
    kind             VARCHAR(10)   NOT NULL,     -- FIRST / FOLLOWUP
    level_code       CHAR(1)        NOT NULL,
    decision         VARCHAR(10),                -- FOLLOWUP: MOVE_UP / STAY
    rating_quality   VARCHAR(10),                -- FIRST: GOOD / OK / NEEDS_WORK
    rating_safety    VARCHAR(10),
    rating_cycle     VARCHAR(10),
    rating_standard  VARCHAR(10),
    comment_text     VARCHAR(1000),
    cert_id          BIGINT,                       -- the assessment it recorded, if any
    answered_by      BIGINT     NOT NULL,
    answered_at      DATETIME(6)      NOT NULL,
    CONSTRAINT pk_shift_evaluation PRIMARY KEY (eval_id),
    CONSTRAINT uq_shift_evaluation UNIQUE (roster_id, employee_id, section_id),
    CONSTRAINT fk_eval_roster   FOREIGN KEY (roster_id)   REFERENCES roster_day (roster_id),
    CONSTRAINT fk_eval_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_eval_section  FOREIGN KEY (section_id)  REFERENCES section (section_id),
    CONSTRAINT fk_eval_level    FOREIGN KEY (level_code)  REFERENCES skill_level (level_code),
    CONSTRAINT fk_eval_cert     FOREIGN KEY (cert_id)     REFERENCES certification (cert_id),
    CONSTRAINT fk_eval_by       FOREIGN KEY (answered_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_eval_kind CHECK (kind IN ('FIRST','FOLLOWUP')),
    CONSTRAINT ck_eval_decision CHECK (decision IS NULL OR decision IN ('MOVE_UP','STAY')),
    CONSTRAINT ck_eval_first CHECK (kind <> 'FIRST' OR (rating_quality IS NOT NULL
        AND rating_safety IS NOT NULL AND rating_cycle IS NOT NULL AND rating_standard IS NOT NULL)),
    CONSTRAINT ck_eval_followup CHECK (kind <> 'FOLLOWUP' OR decision IS NOT NULL)
);

CREATE INDEX ix_eval_emp_section ON shift_evaluation (employee_id, section_id);

-- Shared crews (owner, 2026-12-03): one tab per line on a shared roster; each person of
-- the crew has a place (section) on each line, planned ahead. "Switch crew to <line>"
-- moves everyone to their place on that line (roster_assignment slots stay the record).
-- line_id = the main line of the tab. One place per person per line per roster.
CREATE TABLE roster_crew_plan (
    plan_id      BIGINT AUTO_INCREMENT,
    roster_id    BIGINT     NOT NULL,
    line_id      BIGINT     NOT NULL,
    employee_id  BIGINT     NOT NULL,
    section_id   BIGINT     NOT NULL,
    created_by   BIGINT,
    created_at   DATETIME(6)      NOT NULL,
    CONSTRAINT pk_roster_crew_plan PRIMARY KEY (plan_id),
    CONSTRAINT uq_roster_crew_plan UNIQUE (roster_id, line_id, employee_id),
    CONSTRAINT fk_rcp_roster   FOREIGN KEY (roster_id)   REFERENCES roster_day (roster_id),
    CONSTRAINT fk_rcp_line     FOREIGN KEY (line_id)     REFERENCES line (line_id),
    CONSTRAINT fk_rcp_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_rcp_section  FOREIGN KEY (section_id)  REFERENCES section (section_id),
    CONSTRAINT fk_rcp_by       FOREIGN KEY (created_by)  REFERENCES hr_common.employee (employee_id)
);

-- Overtime (Phase 8, owner 2026-12-03): people of the ending shift stay into the next
-- shift, from its start to its lunch (4 h). work_date + shift_code = the NEXT (receiving)
-- shift. A need = "this section needs someone to stay"; the people who stay are
-- roster_assignment rows on the receiving roster with source OVERTIME.
CREATE TABLE overtime_need (
    need_id      BIGINT AUTO_INCREMENT,
    work_date    DATE           NOT NULL,
    shift_code   VARCHAR(10)   NOT NULL,
    section_id   BIGINT     NOT NULL,
    created_by   BIGINT     NOT NULL,
    created_at   DATETIME(6)      NOT NULL,
    CONSTRAINT pk_overtime_need PRIMARY KEY (need_id),
    CONSTRAINT uq_overtime_need UNIQUE (work_date, shift_code, section_id),
    CONSTRAINT fk_otn_shift   FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_otn_section FOREIGN KEY (section_id) REFERENCES section (section_id),
    CONSTRAINT fk_otn_by      FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id)
);

-- Nobody certified can stay (owner, 2026-12-03): a next-shift person (employee_id) moves to
-- the section that needs overtime (section_id) until lunch; the section they would have
-- started on (from_section_id, NULL = not placed) is taken by an ending-shift person who
-- stays (stayer_id, certified there; NULL = the next shift's TL fills it). Proposed by the
-- ending shift's SV (or ADMIN), confirmed or refused by the next shift's SV (or ADMIN).
CREATE TABLE overtime_swap (
    swap_id          BIGINT AUTO_INCREMENT,
    work_date        DATE           NOT NULL,
    shift_code       VARCHAR(10)   NOT NULL,
    section_id       BIGINT     NOT NULL,
    employee_id      BIGINT     NOT NULL,
    from_section_id  BIGINT,
    stayer_id        BIGINT,
    status           VARCHAR(10)   DEFAULT 'PROPOSED' NOT NULL,
    proposed_by      BIGINT     NOT NULL,
    proposed_at      DATETIME(6)      NOT NULL,
    decided_by       BIGINT,
    decided_at       DATETIME(6),
    CONSTRAINT pk_overtime_swap PRIMARY KEY (swap_id),
    CONSTRAINT fk_ots_shift    FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_ots_section  FOREIGN KEY (section_id) REFERENCES section (section_id),
    CONSTRAINT fk_ots_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_ots_from     FOREIGN KEY (from_section_id) REFERENCES section (section_id),
    CONSTRAINT fk_ots_stayer   FOREIGN KEY (stayer_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_ots_proposer FOREIGN KEY (proposed_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_ots_decider  FOREIGN KEY (decided_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_ots_status CHECK (status IN ('PROPOSED','CONFIRMED','REFUSED')),
    CONSTRAINT ck_ots_decided CHECK (status = 'PROPOSED' OR (decided_by IS NOT NULL AND decided_at IS NOT NULL))
);

CREATE INDEX ix_ots_day ON overtime_swap (work_date, shift_code);

-- Forklift drivers (owner, 2026-12-04): a pool of drivers kept by ADMIN, like the team
-- leaders. Each main line can have one driver per shift (line_driver; a driver of that
-- shift; one driver may serve several lines). Drivers of the pool with no line on their
-- shift are the SPARES. No licence data (owner: being in the pool is enough).
CREATE TABLE forklift_driver (
    employee_id  BIGINT     NOT NULL,
    added_by     BIGINT,
    added_at     DATETIME(6)      NOT NULL,
    CONSTRAINT pk_forklift_driver PRIMARY KEY (employee_id),
    CONSTRAINT fk_fd_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_fd_by       FOREIGN KEY (added_by)    REFERENCES hr_common.employee (employee_id)
);

CREATE TABLE line_driver (
    line_id      BIGINT         NOT NULL,
    shift_code   VARCHAR(10)  NOT NULL,
    employee_id  BIGINT         NOT NULL,
    CONSTRAINT pk_line_driver PRIMARY KEY (line_id, shift_code),
    CONSTRAINT fk_ld_line     FOREIGN KEY (line_id)     REFERENCES line (line_id),
    CONSTRAINT fk_ld_shift    FOREIGN KEY (shift_code)  REFERENCES shift (shift_code),
    CONSTRAINT fk_ld_driver   FOREIGN KEY (employee_id) REFERENCES forklift_driver (employee_id)
);

-- Who drove the forklift for a line on a roster: one row = one driver for a time slot
-- (minutes from the shift start, like roster_assignment). line_id = the main line served
-- (a shared-crew roster holds several). kind ASSIGNED = the line's driver, placed when the
-- roster starts; SPARE = a spare who replaced them from a time. The same driver can be on
-- several rosters at once (one driver serves several lines). Attendance as on
-- roster_assignment (ABSENT + NONE = "attendance pending").
CREATE TABLE roster_driver (
    driver_row_id   BIGINT AUTO_INCREMENT,
    roster_id       BIGINT     NOT NULL,
    work_date       DATE           NOT NULL,
    shift_code      VARCHAR(10)   NOT NULL,
    line_id         BIGINT     NOT NULL,
    employee_id     BIGINT     NOT NULL,
    slot_start      INT      DEFAULT 0 NOT NULL,
    slot_end        INT      NOT NULL,
    kind            VARCHAR(10)   DEFAULT 'ASSIGNED' NOT NULL,
    attendance      VARCHAR(10)   DEFAULT 'ABSENT' NOT NULL,
    attendance_src  VARCHAR(10)   DEFAULT 'NONE' NOT NULL,
    updated_by      BIGINT,
    updated_at      DATETIME(6)      NOT NULL,
    CONSTRAINT pk_roster_driver PRIMARY KEY (driver_row_id),
    CONSTRAINT fk_rd_roster   FOREIGN KEY (roster_id, work_date, shift_code)
        REFERENCES roster_day (roster_id, work_date, shift_code),
    CONSTRAINT fk_rd_line     FOREIGN KEY (line_id)     REFERENCES line (line_id),
    CONSTRAINT fk_rd_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_rd_updater  FOREIGN KEY (updated_by)  REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_rd_slot CHECK (slot_start >= 0 AND slot_end > slot_start),
    CONSTRAINT ck_rd_kind CHECK (kind IN ('ASSIGNED','SPARE')),
    CONSTRAINT ck_rd_attendance CHECK (attendance IN ('PRESENT','ABSENT')),
    CONSTRAINT ck_rd_att_src CHECK (attendance_src IN ('NONE','PUNCH','MANUAL'))
);

CREATE INDEX ix_rd_roster ON roster_driver (roster_id);
CREATE INDEX ix_rd_day ON roster_driver (work_date, shift_code, employee_id);

-- Breaks during which a roster's line keeps running (default: the line stops).
CREATE TABLE roster_break_run (
    roster_id    BIGINT     NOT NULL,
    break_id     BIGINT     NOT NULL,
    CONSTRAINT pk_roster_break_run PRIMARY KEY (roster_id, break_id),
    CONSTRAINT fk_rbr_roster FOREIGN KEY (roster_id) REFERENCES roster_day (roster_id),
    CONSTRAINT fk_rbr_break  FOREIGN KEY (break_id) REFERENCES shift_break (break_id)
);

-- Line stopped during the shift (owner, 2026-12-04): from a time, until it is restarted
-- (to_min NULL = still stopped, i.e. to the end of the shift). While stopped the roster is
-- not checked (no empty spot, short of qualified, or driver alerts), like a break the line
-- stops for. Minutes from the shift start.
CREATE TABLE roster_stop (
    stop_id      BIGINT AUTO_INCREMENT,
    roster_id    BIGINT     NOT NULL,
    from_min     INT      NOT NULL,
    to_min       INT,
    created_by   BIGINT,
    created_at   DATETIME(6)      NOT NULL,
    CONSTRAINT pk_roster_stop PRIMARY KEY (stop_id),
    CONSTRAINT fk_rs_roster  FOREIGN KEY (roster_id)  REFERENCES roster_day (roster_id),
    CONSTRAINT fk_rs_creator FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_rs_times CHECK (from_min >= 0 AND (to_min IS NULL OR to_min > from_min))
);
CREATE INDEX ix_rs_roster ON roster_stop (roster_id);

-- A line of a roster group that does not run that day (owner, 2026-12-21): one roster lists
-- several main lines (e.g. the RAIL ROOF / SUNROOF lines); some days only one or two run.
-- line_id = the main line (its sublines follow). Its sections are not checked (empty spots,
-- critical, coverage to start) while the row exists; deleting the row = it runs again.
CREATE TABLE roster_line_off (
    roster_id    BIGINT      NOT NULL,
    line_id      BIGINT      NOT NULL,
    created_by   BIGINT,
    created_at   DATETIME(6) NOT NULL,
    CONSTRAINT pk_roster_line_off PRIMARY KEY (roster_id, line_id),
    CONSTRAINT fk_rlo_roster  FOREIGN KEY (roster_id)  REFERENCES roster_day (roster_id),
    CONSTRAINT fk_rlo_line    FOREIGN KEY (line_id)    REFERENCES line (line_id),
    CONSTRAINT fk_rlo_creator FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id)
);

-- Attendance (owner, 2026-12-05; ONE mark per person per day since 2026-12-10): present or
-- absent in the plant for a work date + shift, whatever roster(s) the person is on (or none
-- yet, or a forklift). No row = "Attendance pending". Marked by a TL/SV/ADMIN (source MANUAL)
-- or from the clock-in report (PUNCH; a MANUAL mark is never changed by it).
CREATE TABLE attendance_mark (
    mark_id      BIGINT AUTO_INCREMENT,
    work_date    DATE               NOT NULL,
    shift_code   VARCHAR(10)  NOT NULL,
    employee_id  BIGINT         NOT NULL,
    attendance   VARCHAR(10)  NOT NULL,
    source       VARCHAR(10)  DEFAULT 'MANUAL' NOT NULL,
    marked_by    BIGINT,
    marked_at    DATETIME(6)          NOT NULL,
    CONSTRAINT pk_attendance_mark PRIMARY KEY (mark_id),
    CONSTRAINT uq_attendance_mark UNIQUE (work_date, shift_code, employee_id),
    CONSTRAINT fk_am_shift  FOREIGN KEY (shift_code)  REFERENCES shift (shift_code),
    CONSTRAINT fk_am_emp    FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_am_marker FOREIGN KEY (marked_by)   REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_am_att CHECK (attendance IN ('PRESENT','ABSENT')),
    -- AUTO = still pending ATTENDANCE_ABSENT_MINUTES after the shift start, marked absent by ASPIRE (2026-12-21)
    CONSTRAINT ck_am_src CHECK (source IN ('MANUAL','PUNCH','AUTO'))
);

-- Plant calendar (owner, 2026-12-05; Phase 11): holiday and shutdown dates. Saturdays and
-- Sundays are always days off (not stored). On a day off a line runs only when planned
-- (line_run_plan); the others start as "Line won't start now" (roster_day NOT_RUN).
-- Per shift since 2026-12-07 (owner: mark a normal weekday as a holiday or cancel production,
-- e.g. severe weather): one row = this shift does not produce on this work date. reason_code =
-- why (HOLIDAY, SHUTDOWN, WEATHER, OUTAGE, OTHER); reason = an optional note (required for OTHER).
CREATE TABLE plant_day_off (
    work_date    DATE               NOT NULL,
    shift_code   VARCHAR(10)  NOT NULL,
    reason_code  VARCHAR(20)  DEFAULT 'HOLIDAY' NOT NULL,
    reason       VARCHAR(100),
    created_by   BIGINT,
    created_at   DATETIME(6)          NOT NULL,
    CONSTRAINT pk_plant_day_off PRIMARY KEY (work_date, shift_code),
    CONSTRAINT fk_pdo_shift   FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_pdo_creator FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_pdo_reason  CHECK (reason_code IN ('HOLIDAY','SHUTDOWN','WEATHER','OUTAGE','OTHER'))
);

-- Weekend / holiday plan (owner, 2026-12-05; Phase 11): a row = this main line is planned to
-- RUN on this day off + shift (no row = not running). Set ahead by the SV of the line's area
-- (their shift) or ADMIN.
CREATE TABLE line_run_plan (
    line_id      BIGINT         NOT NULL,
    work_date    DATE               NOT NULL,
    shift_code   VARCHAR(10)  NOT NULL,
    planned_by   BIGINT,
    planned_at   DATETIME(6)          NOT NULL,
    CONSTRAINT pk_line_run_plan PRIMARY KEY (line_id, work_date, shift_code),
    CONSTRAINT fk_lrp_line    FOREIGN KEY (line_id)    REFERENCES line (line_id),
    CONSTRAINT fk_lrp_shift   FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_lrp_planner FOREIGN KEY (planned_by) REFERENCES hr_common.employee (employee_id)
);

-- Planned absences (owner, 2026-12-05; Phase 11), recorded by an SV or ADMIN on the day or
-- ahead. LATE = arrives at to_min; EARLY = leaves at from_min; OUT = out from_min to to_min
-- (minutes from the shift start, one date + shift); DAYS = whole days date_from..date_to (any
-- shift; no times). While planned out a person does not count on the roster (their spot
-- shows empty unless someone else is placed); whole days also keep them off the copied crew.
-- Cancelled ones stay (status CANCELLED) for the record.
CREATE TABLE planned_absence (
    absence_id    BIGINT AUTO_INCREMENT,
    employee_id   BIGINT         NOT NULL,
    kind          VARCHAR(10)  NOT NULL,
    date_from     DATE               NOT NULL,
    date_to       DATE               NOT NULL,
    shift_code    VARCHAR(10),
    from_min      INT,
    to_min        INT,
    reason_code   VARCHAR(20),
    note          VARCHAR(200),
    status        VARCHAR(10)  DEFAULT 'ACTIVE' NOT NULL,
    created_by    BIGINT,
    created_at    DATETIME(6)          NOT NULL,
    cancelled_by  BIGINT,
    cancelled_at  DATETIME(6),
    CONSTRAINT pk_planned_absence PRIMARY KEY (absence_id),
    CONSTRAINT fk_pa_emp       FOREIGN KEY (employee_id)  REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_pa_shift     FOREIGN KEY (shift_code)   REFERENCES shift (shift_code),
    CONSTRAINT fk_pa_creator   FOREIGN KEY (created_by)   REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_pa_canceller FOREIGN KEY (cancelled_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_pa_kind   CHECK (kind IN ('LATE','EARLY','OUT','DAYS')),
    CONSTRAINT ck_pa_status CHECK (status IN ('ACTIVE','CANCELLED')),
    -- Excuse (owner, 2026-12-05): OTHER needs the note (service check). Older rows: none.
    CONSTRAINT ck_pa_reason CHECK (reason_code IS NULL OR reason_code IN ('DOCTOR','IMMIGRATION','PERSONAL','OTHER')),
    CONSTRAINT ck_pa_dates  CHECK (date_to >= date_from),
    CONSTRAINT ck_pa_times  CHECK (kind = 'DAYS' OR (shift_code IS NOT NULL AND date_to = date_from
                                   AND from_min IS NOT NULL AND to_min IS NOT NULL AND to_min > from_min AND from_min >= 0))
);
CREATE INDEX ix_pa_dates ON planned_absence (date_from, date_to);


-- ---------------------------------------------------------------------
-- Warnings (owner, 2026-12-05). An SV issues a disciplinary or negligence warning; HR's
-- attendance CSV creates attendance warnings (one row = one warning). Fixed ladder per group
-- (attendance / conduct = disciplinary + negligence): VERBAL -> FIRST -> SECOND -> THIRD ->
-- TERMINATION, the next step after the highest warning of the group in the
-- WARNING_COUNT_MONTHS before the incident (cancelled ones do not count). Every warning is
-- SERVED by an SV of the person's shift: the worker signs (agrees or not) or refuses to sign
-- with a reason, and the SV signs. The worker's signature is kept here (not in the signature
-- table) so it is only shown to people who may see the warning. Nothing is deleted:
-- withdrawn = CANCELLED (HR / ADMIN, with a note).
-- ---------------------------------------------------------------------
CREATE TABLE warning (
    warning_id        BIGINT AUTO_INCREMENT,
    employee_id       BIGINT          NOT NULL,
    kind              VARCHAR(12)   NOT NULL,
    level_code        VARCHAR(12)   NOT NULL,
    incident_date     DATE                NOT NULL,
    reason            VARCHAR(2000) NOT NULL,
    improvement_plan  VARCHAR(2000),          -- required by the time it is served
    status            VARCHAR(10)   DEFAULT 'TO_SERVE' NOT NULL,
    source            VARCHAR(10)   NOT NULL,
    import_id         BIGINT,
    import_key        VARCHAR(64),            -- HR row fingerprint: re-import = nothing new
    created_by        BIGINT,                   -- NULL = HR import (see import_id)
    created_at        DATETIME(6)           NOT NULL,
    served_by         BIGINT,
    served_at         DATETIME(6),
    sv_signature_id   BIGINT,
    worker_agrees_yn  CHAR(1),
    worker_comment    VARCHAR(1000),
    worker_refused_yn CHAR(1)             DEFAULT 'N' NOT NULL,
    refusal_reason    VARCHAR(1000),
    worker_signature  LONGBLOB,
    cancelled_by      BIGINT,
    cancelled_at      DATETIME(6),
    cancel_note       VARCHAR(1000),
    CONSTRAINT pk_warning PRIMARY KEY (warning_id),
    CONSTRAINT uq_warning_import UNIQUE (import_key),
    CONSTRAINT fk_warning_emp     FOREIGN KEY (employee_id)     REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_warning_creator FOREIGN KEY (created_by)      REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_warning_server  FOREIGN KEY (served_by)       REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_warning_canc    FOREIGN KEY (cancelled_by)    REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_warning_svsig   FOREIGN KEY (sv_signature_id) REFERENCES signature (signature_id),
    CONSTRAINT ck_warning_kind   CHECK (kind IN ('DISCIPLINARY','NEGLIGENCE','ATTENDANCE')),
    CONSTRAINT ck_warning_level  CHECK (level_code IN ('VERBAL','FIRST','SECOND','THIRD','TERMINATION')),
    CONSTRAINT ck_warning_status CHECK (status IN ('TO_SERVE','SERVED','CANCELLED')),
    CONSTRAINT ck_warning_source CHECK (source IN ('MANUAL','HR_IMPORT')),
    CONSTRAINT ck_warning_refused CHECK (worker_refused_yn IN ('Y','N')),
    CONSTRAINT ck_warning_served CHECK (status <> 'SERVED' OR (served_by IS NOT NULL
                                        AND sv_signature_id IS NOT NULL AND improvement_plan IS NOT NULL
                                        AND (worker_refused_yn = 'Y' OR worker_signature IS NOT NULL)))
);
CREATE INDEX ix_warning_emp ON warning (employee_id, kind, incident_date);


-- ---------------------------------------------------------------------
-- Trainings (owner, 2026-12-05). The Training Manager (role TRAINING) creates training
-- types (Forklift driving, CO2 welding, ...) with their rules, then records a certificate
-- per person. A station can need trainings (station_training): whoever is placed on its
-- section must hold every one of them (valid, ACTIVE) AND be U/O on the section.
-- driver_yn = Y: forklift drivers must hold it to be placed on a roster.
-- ---------------------------------------------------------------------
CREATE TABLE training (
    training_id      BIGINT AUTO_INCREMENT,
    code             VARCHAR(30)   NOT NULL,
    name             VARCHAR(100)  NOT NULL,   -- English
    name_es          VARCHAR(100),             -- NULL = English shown
    name_ko          VARCHAR(100),
    description      VARCHAR(1000),
    validity_months  INT,                      -- NULL = never expires
    passing_score    DECIMAL(5,1),                    -- percent; NULL = pass / fail, no score
    approver_role    VARCHAR(10)   DEFAULT 'NONE' NOT NULL,
    driver_yn        CHAR(1)             DEFAULT 'N' NOT NULL,
    active_yn        CHAR(1)             DEFAULT 'Y' NOT NULL,
    created_by       BIGINT,
    created_at       DATETIME(6)           DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_training PRIMARY KEY (training_id),
    CONSTRAINT uq_training_code UNIQUE (code),
    CONSTRAINT fk_training_creator FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_training_approver CHECK (approver_role IN ('NONE','SV','QUALITY','TRAINING')),
    CONSTRAINT ck_training_driver CHECK (driver_yn IN ('Y','N')),
    CONSTRAINT ck_training_active CHECK (active_yn IN ('Y','N')),
    CONSTRAINT ck_training_valid CHECK (validity_months IS NULL OR validity_months BETWEEN 1 AND 120),
    CONSTRAINT ck_training_score CHECK (passing_score IS NULL OR passing_score BETWEEN 0 AND 100)
);

-- One certificate per person + training attempt. Statuses: FAILED (score under the passing
-- score; kept as a record), PENDING -> ACTIVE / REJECTED, ACTIVE -> VOIDED / SUPERSEDED.
-- At most one PENDING and one ACTIVE per person + training (service checks).
-- Expires = trained_on + validity_months.
CREATE TABLE training_cert (
    tcert_id              BIGINT AUTO_INCREMENT,
    training_id           BIGINT          NOT NULL,
    employee_id           BIGINT          NOT NULL,
    trained_on            DATE                NOT NULL,
    score                 DECIMAL(5,1),
    trainer_name          VARCHAR(100),
    note                  VARCHAR(1000),
    status                VARCHAR(10)   NOT NULL,
    expires_on            DATE,
    recorded_by           BIGINT          NOT NULL,
    recorded_at           DATETIME(6)           NOT NULL,
    recorder_signature_id BIGINT          NOT NULL,
    decided_by            BIGINT,
    decided_at            DATETIME(6),
    decision_note         VARCHAR(1000),
    approver_signature_id BIGINT,
    voided_by             BIGINT,
    voided_at             DATETIME(6),
    void_note             VARCHAR(1000),
    superseded_by_id      BIGINT,
    CONSTRAINT pk_training_cert PRIMARY KEY (tcert_id),
    CONSTRAINT fk_tcert_training FOREIGN KEY (training_id) REFERENCES training (training_id),
    CONSTRAINT fk_tcert_emp      FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_tcert_rec      FOREIGN KEY (recorded_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_tcert_dec      FOREIGN KEY (decided_by)  REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_tcert_void     FOREIGN KEY (voided_by)   REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_tcert_recsig   FOREIGN KEY (recorder_signature_id) REFERENCES signature (signature_id),
    CONSTRAINT fk_tcert_appsig   FOREIGN KEY (approver_signature_id) REFERENCES signature (signature_id),
    CONSTRAINT fk_tcert_super    FOREIGN KEY (superseded_by_id) REFERENCES training_cert (tcert_id),
    CONSTRAINT ck_tcert_status CHECK (status IN ('FAILED','PENDING','ACTIVE','REJECTED','VOIDED','SUPERSEDED'))
);
CREATE INDEX ix_tcert_emp ON training_cert (employee_id, training_id, status);

CREATE TABLE station_training (
    station_id   BIGINT  NOT NULL,
    training_id  BIGINT  NOT NULL,
    CONSTRAINT pk_station_training PRIMARY KEY (station_id, training_id),
    CONSTRAINT fk_st_tr_station  FOREIGN KEY (station_id)  REFERENCES station (station_id),
    CONSTRAINT fk_st_tr_training FOREIGN KEY (training_id) REFERENCES training (training_id)
);


-- ---------------------------------------------------------------------
-- New hires (owner, 2026-12-05): people hired in the last 90 days get follow-ups on day
-- 30, 60 and 90. Each follow-up has two parts, written separately: the supervisor's and
-- that of a team leader who worked with them recently. Each part = comment, rating
-- (ON_TRACK / NEEDS_SUPPORT / CONCERN) and the writer's drawn signature. One row per
-- person + milestone, made when the first part is written. Nothing is deleted.
-- ---------------------------------------------------------------------
CREATE TABLE hire_followup (
    followup_id      BIGINT AUTO_INCREMENT,
    employee_id      BIGINT          NOT NULL,
    milestone        INT           NOT NULL,     -- 30, 60 or 90 (days after hire)
    sv_id            BIGINT,
    sv_comment       VARCHAR(2000),
    sv_rating        VARCHAR(15),
    sv_signature_id  BIGINT,
    sv_at            DATETIME(6),
    tl_id            BIGINT,
    tl_comment       VARCHAR(2000),
    tl_rating        VARCHAR(15),
    tl_signature_id  BIGINT,
    tl_at            DATETIME(6),
    CONSTRAINT pk_hire_followup PRIMARY KEY (followup_id),
    CONSTRAINT uq_hire_followup UNIQUE (employee_id, milestone),
    CONSTRAINT ck_hire_followup_ms CHECK (milestone IN (30, 60, 90)),
    CONSTRAINT ck_hire_followup_svr CHECK (sv_rating IS NULL OR sv_rating IN ('ON_TRACK', 'NEEDS_SUPPORT', 'CONCERN')),
    CONSTRAINT ck_hire_followup_tlr CHECK (tl_rating IS NULL OR tl_rating IN ('ON_TRACK', 'NEEDS_SUPPORT', 'CONCERN')),
    CONSTRAINT fk_hire_followup_emp FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_hire_followup_sv  FOREIGN KEY (sv_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_hire_followup_tl  FOREIGN KEY (tl_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_hire_followup_svs FOREIGN KEY (sv_signature_id) REFERENCES signature (signature_id),
    CONSTRAINT fk_hire_followup_tls FOREIGN KEY (tl_signature_id) REFERENCES signature (signature_id)
);

-- New-hire training sessions (owner, 2026-12-05): one session, many attendees, PDFs attached
-- (attendance list, test results). Recorded by the Training Manager, HR or ADMIN.
CREATE TABLE hire_training (
    session_id    BIGINT AUTO_INCREMENT,
    held_on       DATE                NOT NULL,
    topic         VARCHAR(200)  NOT NULL,
    trainer_name  VARCHAR(100),
    note          VARCHAR(1000),
    active_yn     CHAR(1)             DEFAULT 'Y' NOT NULL,   -- 'N' = cancelled (kept)
    created_by    BIGINT          NOT NULL,
    created_at    DATETIME(6)           NOT NULL,
    CONSTRAINT pk_hire_training PRIMARY KEY (session_id),
    CONSTRAINT ck_hire_training_active CHECK (active_yn IN ('Y', 'N')),
    CONSTRAINT fk_hire_training_by FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id)
);

CREATE TABLE hire_training_attendee (
    session_id   BIGINT  NOT NULL,
    employee_id  BIGINT  NOT NULL,
    CONSTRAINT pk_hire_training_att PRIMARY KEY (session_id, employee_id),
    CONSTRAINT fk_hire_training_att_s FOREIGN KEY (session_id) REFERENCES hire_training (session_id),
    CONSTRAINT fk_hire_training_att_e FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id)
);

-- PDF files of a session (checked to be a PDF, at most 10 MB). "Removed" files are hidden, kept.
CREATE TABLE hire_training_file (
    file_id      BIGINT AUTO_INCREMENT,
    session_id   BIGINT          NOT NULL,
    kind         VARCHAR(12)   NOT NULL,     -- ATTENDANCE, TEST, OTHER
    file_name    VARCHAR(200)  NOT NULL,
    size_bytes   BIGINT          NOT NULL,
    content      LONGBLOB                NOT NULL,
    uploaded_by  BIGINT          NOT NULL,
    uploaded_at  DATETIME(6)           NOT NULL,
    removed_yn   CHAR(1)             DEFAULT 'N' NOT NULL,
    CONSTRAINT pk_hire_training_file PRIMARY KEY (file_id),
    CONSTRAINT ck_hire_training_file_kind CHECK (kind IN ('ATTENDANCE', 'TEST', 'OTHER')),
    CONSTRAINT ck_hire_training_file_rm CHECK (removed_yn IN ('Y', 'N')),
    CONSTRAINT fk_hire_training_file_s FOREIGN KEY (session_id) REFERENCES hire_training (session_id),
    CONSTRAINT fk_hire_training_file_by FOREIGN KEY (uploaded_by) REFERENCES hr_common.employee (employee_id)
);


-- ---------------------------------------------------------------------
-- ADP imports (employees, punches, plant structure) and clock punches
-- ---------------------------------------------------------------------
CREATE TABLE adp_import (
    import_id      BIGINT AUTO_INCREMENT,
    import_kind    VARCHAR(12)   NOT NULL,     -- EMPLOYEES / PUNCHES / STRUCTURE
    source         VARCHAR(10)   NOT NULL,     -- UPLOAD / FOLDER
    file_name      VARCHAR(200),
    status         VARCHAR(10)   DEFAULT 'RUNNING' NOT NULL,
    rows_read      INT      DEFAULT 0 NOT NULL,
    rows_ok        INT      DEFAULT 0 NOT NULL,
    rows_skipped   INT      DEFAULT 0 NOT NULL,
    message        VARCHAR(4000),              -- English only (bytes); skipped-row report
    started_by     BIGINT,                  -- NULL for folder imports
    started_at     DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    finished_at    DATETIME(6),
    CONSTRAINT pk_adp_import PRIMARY KEY (import_id),
    CONSTRAINT fk_adp_import_user FOREIGN KEY (started_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_adp_import_kind CHECK (import_kind IN ('EMPLOYEES','PUNCHES','STRUCTURE','WARNINGS')),
    CONSTRAINT ck_adp_import_src CHECK (source IN ('UPLOAD','FOLDER')),
    CONSTRAINT ck_adp_import_status CHECK (status IN ('RUNNING','OK','PARTIAL','FAILED'))
);
-- Warnings from HR's attendance CSV point at their import (table warning is above).
ALTER TABLE warning ADD CONSTRAINT fk_warning_import FOREIGN KEY (import_id) REFERENCES adp_import (import_id);

CREATE TABLE clock_punch (
    punch_id     BIGINT AUTO_INCREMENT,
    employee_id  BIGINT     NOT NULL,
    punch_at     DATETIME(6)      NOT NULL,       -- clock-in, local plant time
    work_date    DATE           NOT NULL,       -- shift date (night shift may cross midnight)
    shift_code   VARCHAR(10)   NOT NULL,
    import_id    BIGINT     NOT NULL,
    CONSTRAINT pk_clock_punch PRIMARY KEY (punch_id),
    CONSTRAINT uq_clock_punch UNIQUE (employee_id, punch_at),   -- re-imports are harmless
    CONSTRAINT fk_punch_employee FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_punch_shift FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_punch_import FOREIGN KEY (import_id) REFERENCES adp_import (import_id)
);

CREATE INDEX ix_punch_day ON clock_punch (work_date, shift_code, employee_id);


-- ---------------------------------------------------------------------
-- Layout pictures (owner, 2026-12-01): one picture per line (where its stations are)
-- and one per area (the building: where each line is; area.layout_from_area_id lets an
-- area use another area's picture, e.g. two areas in one building). ADMIN uploads them
-- and drags a box over each station (or, on an area picture, each line). Boxes are kept
-- as percentages of the picture, so they fit any screen size.
-- ---------------------------------------------------------------------
CREATE TABLE layout_image (
    image_id      BIGINT AUTO_INCREMENT,
    line_id       BIGINT,                          -- a line's picture, or
    area_id       BIGINT,                          -- an area's picture (exactly one is set)
    content_type  VARCHAR(30)   NOT NULL,         -- image/png or image/jpeg
    image_data    LONGBLOB           NOT NULL,
    width_px      INT      NOT NULL,
    height_px     INT      NOT NULL,
    uploaded_by   BIGINT     NOT NULL,
    uploaded_at   DATETIME(6)      NOT NULL,
    CONSTRAINT pk_layout_image PRIMARY KEY (image_id),
    CONSTRAINT uq_layout_image_line UNIQUE (line_id),
    CONSTRAINT uq_layout_image_area UNIQUE (area_id),
    CONSTRAINT fk_layout_image_line FOREIGN KEY (line_id) REFERENCES line (line_id),
    CONSTRAINT fk_layout_image_area FOREIGN KEY (area_id) REFERENCES area (area_id),
    CONSTRAINT fk_layout_image_by FOREIGN KEY (uploaded_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_layout_image_type CHECK (content_type IN ('image/png','image/jpeg')),
    CONSTRAINT ck_layout_image_owner CHECK ((line_id IS NOT NULL AND area_id IS NULL)
        OR (line_id IS NULL AND area_id IS NOT NULL))
);

-- Part produced (owner, 2026-12-10): a short spinning 3D video (MP4) or a still picture (PNG / JPEG) of
-- the part a line makes, shown small over the layout picture on the roster. One per line (main line or
-- subline; a subline without one shows its main line's); uploaded by ADMIN on the line page.
CREATE TABLE line_part_video (
    line_id       BIGINT     NOT NULL,
    content_type  VARCHAR(20)   DEFAULT 'video/mp4' NOT NULL,
    video_data    LONGBLOB           NOT NULL,
    byte_size     BIGINT     NOT NULL,
    uploaded_by   BIGINT     NOT NULL,
    uploaded_at   DATETIME(6)      NOT NULL,
    CONSTRAINT pk_line_part_video PRIMARY KEY (line_id),
    CONSTRAINT fk_part_video_line FOREIGN KEY (line_id) REFERENCES line (line_id),
    CONSTRAINT fk_part_video_by FOREIGN KEY (uploaded_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_part_video_type CHECK (content_type IN ('video/mp4','image/png','image/jpeg'))
);

-- Quality defects (owner, 2026-12-11). QUALITY records a defect (title, the lines it concerns) and its
-- first occurrence (date, description, pictures); every recurrence is another occurrence. For each
-- occurrence the TL and the SV of every line on every shift sign (quality_leader_sign), then they have
-- the team members working on those lines sign on the tablet (quality_worker_sign, the drawing kept).
-- A defect never closes (owner). Nothing is deleted.
-- Changed 2026-12-11 (owner): category + type from fixed lists (codes in QualityDefect.CATEGORIES,
-- texts in the message files) instead of a title; optional section and station; a defect report can be
-- discarded (kept, with who, when and why). critical_yn (owner, 2026-12-11): Y = people working on the
-- lines (or section) later must sign the latest occurrence too.
-- Floor trainings (owner, 2026-12-11): the same tables hold QUALITY trainings (a defect: category + type)
-- and GENERAL trainings (e.g. no overstacking: a title, no category / type, no where found / root cause).
CREATE TABLE quality_defect (
    defect_id     BIGINT AUTO_INCREMENT,
    kind_code     VARCHAR(10)   DEFAULT 'QUALITY' NOT NULL,
    title         VARCHAR(200),                -- GENERAL only
    category_code VARCHAR(20),                 -- QUALITY only
    type_code     VARCHAR(40),                 -- QUALITY only
    section_id    BIGINT,
    station_id    BIGINT,
    critical_yn   CHAR(1)             DEFAULT 'N' NOT NULL,
    status        VARCHAR(12)   DEFAULT 'OPEN' NOT NULL,
    created_by    BIGINT          NOT NULL,
    created_at    DATETIME(6)           NOT NULL,
    updated_by    BIGINT,
    updated_at    DATETIME(6),
    discarded_by  BIGINT,
    discarded_at  DATETIME(6),
    discard_note  VARCHAR(1000),
    CONSTRAINT pk_quality_defect PRIMARY KEY (defect_id),
    CONSTRAINT fk_qd_creator FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_qd_updater FOREIGN KEY (updated_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_qd_discarder FOREIGN KEY (discarded_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_qd_section FOREIGN KEY (section_id) REFERENCES section (section_id),
    CONSTRAINT fk_qd_station FOREIGN KEY (station_id) REFERENCES station (station_id),
    CONSTRAINT ck_qd_critical CHECK (critical_yn IN ('Y','N')),
    CONSTRAINT ck_qd_kind CHECK ((kind_code = 'QUALITY' AND category_code IS NOT NULL AND type_code IS NOT NULL)
        OR (kind_code = 'GENERAL' AND title IS NOT NULL)),
    CONSTRAINT ck_qd_status CHECK (status IN ('OPEN','DISCARDED'))
);

-- The lines (main lines or sublines) a defect concerns.
CREATE TABLE quality_defect_line (
    defect_id     BIGINT     NOT NULL,
    line_id       BIGINT     NOT NULL,
    CONSTRAINT pk_quality_defect_line PRIMARY KEY (defect_id, line_id),
    CONSTRAINT fk_qdl_defect FOREIGN KEY (defect_id) REFERENCES quality_defect (defect_id),
    CONSTRAINT fk_qdl_line   FOREIGN KEY (line_id)   REFERENCES line (line_id)
);

-- Each time the defect happened: seq 1 = the first time, 2, 3 ... = recurrences.
-- work_date = the work date when it was recorded (the crews asked to sign are counted from it).
CREATE TABLE quality_occurrence (
    occurrence_id BIGINT AUTO_INCREMENT,
    defect_id     BIGINT          NOT NULL,
    seq           INT           NOT NULL,
    occurred_on   DATE                NOT NULL,
    work_date     DATE                NOT NULL,
    description   VARCHAR(2000) NOT NULL,
    found_at      VARCHAR(12),                 -- QUALITY only
    root_cause    VARCHAR(2000),               -- QUALITY only
    status        VARCHAR(12)   DEFAULT 'OPEN' NOT NULL,
    recorded_by   BIGINT          NOT NULL,
    recorded_at   DATETIME(6)           NOT NULL,
    updated_by    BIGINT,
    updated_at    DATETIME(6),
    discarded_by  BIGINT,
    discarded_at  DATETIME(6),
    discard_note  VARCHAR(1000),
    CONSTRAINT pk_quality_occurrence PRIMARY KEY (occurrence_id),
    CONSTRAINT uq_quality_occurrence UNIQUE (defect_id, seq),
    CONSTRAINT fk_qo_defect   FOREIGN KEY (defect_id)   REFERENCES quality_defect (defect_id),
    CONSTRAINT fk_qo_recorder FOREIGN KEY (recorded_by) REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_qo_updater  FOREIGN KEY (updated_by)  REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_qo_discarder FOREIGN KEY (discarded_by) REFERENCES hr_common.employee (employee_id),
    -- Where it was found (owner): PLANT = AJIN production floor, SALES, CUSTOMER (KGA, HMMA).
    CONSTRAINT ck_qo_found  CHECK (found_at IN ('PLANT','SALES','CUSTOMER')),
    CONSTRAINT ck_qo_status CHECK (status IN ('OPEN','DISCARDED'))
);

-- Pictures of an occurrence (PNG / JPEG, checked by content).
CREATE TABLE quality_picture (
    picture_id    BIGINT AUTO_INCREMENT,
    occurrence_id BIGINT          NOT NULL,
    content_type  VARCHAR(20)   NOT NULL,
    image_data    LONGBLOB                NOT NULL,
    byte_size     BIGINT          NOT NULL,
    uploaded_by   BIGINT          NOT NULL,
    uploaded_at   DATETIME(6)           NOT NULL,
    removed_by    BIGINT,
    removed_at    DATETIME(6),
    CONSTRAINT pk_quality_picture PRIMARY KEY (picture_id),
    CONSTRAINT fk_qp_remover    FOREIGN KEY (removed_by)    REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_qp_occurrence FOREIGN KEY (occurrence_id) REFERENCES quality_occurrence (occurrence_id),
    CONSTRAINT fk_qp_uploader   FOREIGN KEY (uploaded_by)   REFERENCES hr_common.employee (employee_id),
    CONSTRAINT ck_qp_type CHECK (content_type IN ('image/png','image/jpeg'))
);
CREATE INDEX ix_qp_occurrence ON quality_picture (occurrence_id);

-- The TL / SV signatures of an occurrence: one per line + shift + role, by the person leading it then.
CREATE TABLE quality_leader_sign (
    occurrence_id BIGINT          NOT NULL,
    line_id       BIGINT          NOT NULL,
    shift_code    VARCHAR(10)   NOT NULL,
    role_code     VARCHAR(10)   NOT NULL,
    employee_id   BIGINT          NOT NULL,
    signature_id  BIGINT          NOT NULL,
    signed_at     DATETIME(6)           NOT NULL,
    CONSTRAINT pk_quality_leader_sign PRIMARY KEY (occurrence_id, line_id, shift_code, role_code),
    CONSTRAINT fk_qls_occurrence FOREIGN KEY (occurrence_id) REFERENCES quality_occurrence (occurrence_id),
    CONSTRAINT fk_qls_line   FOREIGN KEY (line_id)      REFERENCES line (line_id),
    CONSTRAINT fk_qls_shift  FOREIGN KEY (shift_code)   REFERENCES shift (shift_code),
    CONSTRAINT fk_qls_emp    FOREIGN KEY (employee_id)  REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_qls_sig    FOREIGN KEY (signature_id) REFERENCES signature (signature_id),
    CONSTRAINT ck_qls_role CHECK (role_code IN ('TL','SV'))
);

-- A team member's signature on an occurrence (drawn on the TL / SV's tablet), once per person.
CREATE TABLE quality_worker_sign (
    sign_id       BIGINT AUTO_INCREMENT,
    occurrence_id BIGINT          NOT NULL,
    employee_id   BIGINT          NOT NULL,
    line_id       BIGINT          NOT NULL,     -- the line they were working on when they signed
    work_date     DATE                NOT NULL,
    shift_code    VARCHAR(10)   NOT NULL,
    signature_png LONGBLOB                NOT NULL,     -- checked PNG (util.SignatureImage)
    requested_by  BIGINT          NOT NULL,     -- the TL / SV holding the tablet
    signed_at     DATETIME(6)           NOT NULL,
    CONSTRAINT pk_quality_worker_sign PRIMARY KEY (sign_id),
    CONSTRAINT uq_quality_worker_sign UNIQUE (occurrence_id, employee_id),
    CONSTRAINT fk_qws_occurrence FOREIGN KEY (occurrence_id) REFERENCES quality_occurrence (occurrence_id),
    CONSTRAINT fk_qws_emp   FOREIGN KEY (employee_id)  REFERENCES hr_common.employee (employee_id),
    CONSTRAINT fk_qws_line  FOREIGN KEY (line_id)      REFERENCES line (line_id),
    CONSTRAINT fk_qws_shift FOREIGN KEY (shift_code)   REFERENCES shift (shift_code),
    CONSTRAINT fk_qws_by    FOREIGN KEY (requested_by) REFERENCES hr_common.employee (employee_id)
);

-- A box on a picture: over a station (line pictures) or over a line (area pictures).
CREATE TABLE layout_spot (
    spot_id       BIGINT AUTO_INCREMENT,
    image_id      BIGINT     NOT NULL,
    station_id    BIGINT,
    line_id       BIGINT,
    x_pct         DECIMAL(7,3)    NOT NULL,   -- left edge, % of the picture width
    y_pct         DECIMAL(7,3)    NOT NULL,   -- top edge, % of the picture height
    w_pct         DECIMAL(7,3)    NOT NULL,
    h_pct         DECIMAL(7,3)    NOT NULL,
    points        VARCHAR(1000),       -- polygon (e.g. an L shape): "x,y x,y ..." in % of
                                             -- the picture; x/y/w/h = its outer box. NULL = rectangle
    CONSTRAINT pk_layout_spot PRIMARY KEY (spot_id),
    CONSTRAINT fk_spot_image   FOREIGN KEY (image_id)   REFERENCES layout_image (image_id),
    CONSTRAINT fk_spot_station FOREIGN KEY (station_id) REFERENCES station (station_id),
    CONSTRAINT fk_spot_line    FOREIGN KEY (line_id)    REFERENCES line (line_id),
    -- One box per station (or line) per picture is kept by LayoutService (the old box is
    -- removed in the same transaction). No UNIQUE (image_id, station_id) here: Oracle counts
    -- two rows (same picture, empty station) as duplicates, which would allow one line box only.
    CONSTRAINT ck_spot_target CHECK ((station_id IS NULL AND line_id IS NOT NULL)
        OR (station_id IS NOT NULL AND line_id IS NULL)),
    CONSTRAINT ck_spot_box CHECK (x_pct >= 0 AND y_pct >= 0 AND w_pct > 0 AND h_pct > 0
        AND x_pct + w_pct <= 100.001 AND y_pct + h_pct <= 100.001)
);

-- A symbol on a line picture (owner, 2026-12-02; for information only): an autoloader,
-- where pallets enter and leave the line (one place for both). Drawn as an IN arrow and
-- an OUT arrow; direction = the way the IN arrow points: R(ight), L(eft), U(p), D(own);
-- the OUT arrow points the opposite way. Drawn as a rectangle (x/y = left/top edge,
-- w/h = size, % of the picture) with the arrows inside.
CREATE TABLE layout_marker (
    marker_id     BIGINT AUTO_INCREMENT,
    image_id      BIGINT     NOT NULL,
    kind          VARCHAR(10)   NOT NULL,
    direction     CHAR(1)        NOT NULL,
    x_pct         DECIMAL(7,3)    NOT NULL,
    y_pct         DECIMAL(7,3)    NOT NULL,
    w_pct         DECIMAL(7,3)    NOT NULL,
    h_pct         DECIMAL(7,3)    NOT NULL,
    CONSTRAINT pk_layout_marker PRIMARY KEY (marker_id),
    CONSTRAINT fk_marker_image FOREIGN KEY (image_id) REFERENCES layout_image (image_id),
    CONSTRAINT ck_marker_kind CHECK (kind IN ('AUTOLOADER')),
    CONSTRAINT ck_marker_dir CHECK (direction IN ('R','L','U','D')),
    CONSTRAINT ck_marker_box CHECK (x_pct >= 0 AND y_pct >= 0 AND w_pct > 0 AND h_pct > 0
        AND x_pct + w_pct <= 100.001 AND y_pct + h_pct <= 100.001)
);


-- ---------------------------------------------------------------------
-- Audit log (English). actor NULL = system job or failed sign-in.
-- ---------------------------------------------------------------------
CREATE TABLE audit_log (
    audit_id     BIGINT AUTO_INCREMENT,
    logged_at    DATETIME(6)      DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    actor_id     BIGINT,
    typed_id     VARCHAR(20),             -- ID typed at sign-in (cooldown count);
                                                -- sign-in code cuts it to 20 characters
    action       VARCHAR(40)   NOT NULL,  -- e.g. LOGIN_FAIL, CERT_APPROVE
    entity       VARCHAR(30),
    entity_id    BIGINT,
    details      VARCHAR(2000),                -- English only (bytes)
    CONSTRAINT pk_audit_log PRIMARY KEY (audit_id),
    CONSTRAINT fk_audit_actor FOREIGN KEY (actor_id) REFERENCES hr_common.employee (employee_id)
);

CREATE INDEX ix_audit_login ON audit_log (typed_id, action, logged_at);
CREATE INDEX ix_audit_entity ON audit_log (entity, entity_id);

-- "Remember me" sign-ins (owner, 2026-12-21): the browser keeps a random token in a
-- cookie for one day; only its SHA-256 hash is stored here, so a copy of this table
-- cannot sign anyone in. Removed at sign-out and when the password changes; an expired
-- row is useless and is cleared at the next sign-in.
CREATE TABLE remember_token (
    token_hash   VARCHAR(64)   NOT NULL,          -- SHA-256 of the cookie value, hex
    employee_id  BIGINT        NOT NULL,
    created_at   DATETIME(6)   DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    expires_at   DATETIME(6)   NOT NULL,
    CONSTRAINT pk_remember_token PRIMARY KEY (token_hash),
    CONSTRAINT fk_remember_emp FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id)
);

CREATE INDEX ix_remember_emp ON remember_token (employee_id);


-- =====================================================================
-- SEED DATA
-- =====================================================================

INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('RECERT_MONTHS', '12', 'Months a certification stays valid after approval');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('EXPIRY_WARNING_DAYS', '30', 'Show certifications expiring within this many days');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('VERSATILITY_O_PERCENT', '150', 'Versatility ranking: an O counts this percent of a U (owner, 2026-12-03: O counts more)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('VERSATILITY_L_PERCENT', '50', 'Versatility ranking: an L counts this percent of a U (owner, 2026-12-03)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('VERSATILITY_I_PERCENT', '25', 'Versatility ranking: an I counts this percent of a U (owner, 2026-12-03)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('ABSENCE_SLOT_HOURS', '4', 'Planned absences: arrive / leave only every this many hours from the shift start (owner, 2026-12-05)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('WARNING_COUNT_MONTHS', '12', 'Warnings: a warning counts toward the next step for this many months after its incident (owner, 2026-12-05)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('ALLOW_SELF_APPROVAL', 'Y', 'Can an SV approve an assessment they recorded? Yes (owner, 2026-12-03)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('NEW_EMPLOYEE_DAYS', '90', 'Probation: end-of-shift questionnaire for people hired within this many days');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('ROSTER_CONFIRM_MINUTES', '30', 'Rosters must be confirmed within this many minutes of the shift start');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('ROSTER_MIN_START_PERCENT', '50', 'A line may be started with at least this percent of its spots covered (owner, 2026-12-10)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('LOGIN_MAX_FAILED_ATTEMPTS', '5', 'Failed sign-ins per typed ID before cooldown');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('LOGIN_COOLDOWN_MINUTES', '15', 'Cooldown window and wait time');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('IDLE_TIMEOUT_MINUTES', '10', 'Sign out after this idle time (shared tablets)');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('IMPORT_POLL_MINUTES', '5', 'How often the drop folder is checked');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('PUNCH_EARLY_MINUTES', '120', 'Punch counts for a shift from this long before start');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('PUNCH_LATE_MINUTES', '240', 'Punch counts for a shift until this long after start');
INSERT INTO app_setting (setting_key, setting_value, description) VALUES
    ('ATTENDANCE_ABSENT_MINUTES', '15', 'Attendance still pending this long after the shift start is marked absent (owner, 2026-12-21)');

-- Default trainings (owner, 2026-12-05). The Training Manager changes their rules on screen
-- and adds others. Approver NONE = a passed certificate is valid at once.
INSERT INTO training (code, name, name_es, name_ko, validity_months, passing_score, approver_role, driver_yn) VALUES
    ('FORKLIFT', 'Forklift driving', 'Manejo de montacargas', '지게차 운전', 36, 80, 'NONE', 'Y');
INSERT INTO training (code, name, name_es, name_ko, validity_months, passing_score, approver_role, driver_yn) VALUES
    ('CO2_WELDING', 'CO2 welding', 'Soldadura CO2', 'CO2 용접', 12, 80, 'NONE', 'N');
INSERT INTO training (code, name, name_es, name_ko, validity_months, passing_score, approver_role, driver_yn) VALUES
    ('BRAZING_INSPECTION', 'Brazing inspection', 'Inspección de soldadura fuerte', '브레이징 검사', 12, 80, 'NONE', 'N');
INSERT INTO training (code, name, name_es, name_ko, validity_months, passing_score, approver_role, driver_yn) VALUES
    ('ALUMINUM_BUFFING', 'Aluminum buffing', 'Pulido de aluminio', '알루미늄 버핑', 12, 80, 'NONE', 'N');
INSERT INTO training (code, name, name_es, name_ko, validity_months, passing_score, approver_role, driver_yn) VALUES
    ('CO2_INSPECTION', 'CO2 inspecting', 'Inspección de soldadura CO2', 'CO2 용접 검사', 12, 80, 'NONE', 'N');

-- Shift times confirmed by the owner (2026-11-24).
INSERT INTO shift (shift_code, name_en, name_es, name_ko, start_time, end_time) VALUES
    ('DAY', 'Day shift', 'Turno de día', '주간', '06:30', '18:30');
INSERT INTO shift (shift_code, name_en, name_es, name_ko, start_time, end_time) VALUES
    ('NIGHT', 'Night shift', 'Turno de noche', '야간', '18:30', '06:30');

-- PLACEHOLDER lunch windows: confirm with production (still open). ADMIN can change them.
INSERT INTO shift_break (shift_code, name_en, name_es, name_ko, start_time, end_time) VALUES
    ('DAY', 'Lunch', 'Comida', '점심', '10:30', '11:15');
INSERT INTO shift_break (shift_code, name_en, name_es, name_ko, start_time, end_time) VALUES
    ('NIGHT', 'Lunch', 'Comida', '식사', '22:30', '23:15');

-- ILUO levels (Spanish/Korean wording needs native review).
INSERT INTO skill_level (level_code, level_rank, name_en, name_es, name_ko, qualified_yn) VALUES
    ('I', 1, 'In training', 'En entrenamiento', '교육 중', 'N');
INSERT INTO skill_level (level_code, level_rank, name_en, name_es, name_ko, qualified_yn) VALUES
    ('L', 2, 'Works with supervision', 'Trabaja con supervisión', '감독 하 작업', 'N');
INSERT INTO skill_level (level_code, level_rank, name_en, name_es, name_ko, qualified_yn) VALUES
    ('U', 3, 'Independent', 'Independiente', '독립 작업', 'Y');
INSERT INTO skill_level (level_code, level_rank, name_en, name_es, name_ko, qualified_yn) VALUES
    ('O', 4, 'Can train others', 'Puede entrenar a otros', '교육 가능', 'Y');

INSERT INTO void_reason (reason_code, name_en, name_es, name_ko, note_required_yn, sort_order) VALUES
    ('QUALITY_ESCAPE', 'Quality escape', 'Escape de calidad', '품질 유출', 'N', 10);
INSERT INTO void_reason (reason_code, name_en, name_es, name_ko, note_required_yn, sort_order) VALUES
    ('FAILED_QC_TRAINING', 'Failed QC training', 'Reprobó capacitación de calidad', '품질 교육 불합격', 'N', 20);
INSERT INTO void_reason (reason_code, name_en, name_es, name_ko, note_required_yn, sort_order) VALUES
    ('PROCESS_CHANGE', 'Process change', 'Cambio de proceso', '공정 변경', 'N', 30);
INSERT INTO void_reason (reason_code, name_en, name_es, name_ko, note_required_yn, sort_order) VALUES
    ('OTHER', 'Other', 'Otro', '기타', 'Y', 99);

COMMIT;
