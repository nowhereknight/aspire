-- Local dev database only (2026-12-07): the plant calendar becomes per shift with a reason code
-- (owner: mark a normal weekday as a holiday or cancel production, e.g. severe weather).
-- Back up first (H2 BACKUP TO), then run with org.h2.tools.RunScript.
-- Existing days off (whole dates) become one row per active shift, reason HOLIDAY, note kept.

CREATE TABLE plant_day_off_old AS SELECT work_date, reason, created_by, created_at FROM plant_day_off;
DROP TABLE plant_day_off;

CREATE TABLE plant_day_off (
    work_date    DATE               NOT NULL,
    shift_code   VARCHAR2(10 CHAR)  NOT NULL,
    reason_code  VARCHAR2(20 CHAR)  DEFAULT 'HOLIDAY' NOT NULL,
    reason       VARCHAR2(100 CHAR),
    created_by   NUMBER(19),
    created_at   TIMESTAMP          NOT NULL,
    CONSTRAINT pk_plant_day_off PRIMARY KEY (work_date, shift_code),
    CONSTRAINT fk_pdo_shift   FOREIGN KEY (shift_code) REFERENCES shift (shift_code),
    CONSTRAINT fk_pdo_creator FOREIGN KEY (created_by) REFERENCES employee (employee_id),
    CONSTRAINT ck_pdo_reason  CHECK (reason_code IN ('HOLIDAY','SHUTDOWN','WEATHER','OUTAGE','OTHER'))
);

INSERT INTO plant_day_off (work_date, shift_code, reason_code, reason, created_by, created_at)
SELECT o.work_date, s.shift_code, 'HOLIDAY', o.reason, o.created_by, o.created_at
FROM plant_day_off_old o CROSS JOIN shift s WHERE s.active_yn = 'Y';

DROP TABLE plant_day_off_old;
