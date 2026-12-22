-- LOCAL DATABASE ONLY (owner, 2026-12-21): a line of a roster group may not run that day.
-- Same as db/01_schema_and_seed.sql. Back up first (H2 BACKUP TO). Safe to run twice.
CREATE TABLE IF NOT EXISTS roster_line_off (
    roster_id    BIGINT      NOT NULL,
    line_id      BIGINT      NOT NULL,
    created_by   BIGINT,
    created_at   DATETIME(6) NOT NULL,
    CONSTRAINT pk_roster_line_off PRIMARY KEY (roster_id, line_id),
    CONSTRAINT fk_rlo_roster  FOREIGN KEY (roster_id)  REFERENCES roster_day (roster_id),
    CONSTRAINT fk_rlo_line    FOREIGN KEY (line_id)    REFERENCES line (line_id),
    CONSTRAINT fk_rlo_creator FOREIGN KEY (created_by) REFERENCES hr_common.employee (employee_id)
);
COMMIT;
