-- Local dev database only (2026-12-11, second step): quality defects get a category + type (fixed lists)
-- instead of a title, an optional section / station, "where was it found" and a possible root cause per
-- occurrence, and discarding (a report or a recurrence) and removing pictures (owner). Same as 01.
-- Back up first (H2 BACKUP TO), then run with org.h2.tools.RunScript (MODE=Oracle in the URL).
-- The one local test defect (weld spatter) becomes CO2 welding / Excessive spatter, found on the floor.

ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS category_code VARCHAR2(20 CHAR) DEFAULT 'CO2' NOT NULL;
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS type_code VARCHAR2(40 CHAR) DEFAULT 'EXCESSIVE_SPATTER' NOT NULL;
ALTER TABLE quality_defect ALTER COLUMN category_code DROP DEFAULT;
ALTER TABLE quality_defect ALTER COLUMN type_code DROP DEFAULT;
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS section_id NUMBER(19);
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS station_id NUMBER(19);
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS status VARCHAR2(12 CHAR) DEFAULT 'OPEN' NOT NULL;
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS discarded_by NUMBER(19);
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS discarded_at TIMESTAMP;
ALTER TABLE quality_defect ADD COLUMN IF NOT EXISTS discard_note VARCHAR2(1000 CHAR);
ALTER TABLE quality_defect DROP COLUMN IF EXISTS title;
ALTER TABLE quality_defect ADD CONSTRAINT IF NOT EXISTS fk_qd_discarder FOREIGN KEY (discarded_by) REFERENCES employee (employee_id);
ALTER TABLE quality_defect ADD CONSTRAINT IF NOT EXISTS fk_qd_section FOREIGN KEY (section_id) REFERENCES section (section_id);
ALTER TABLE quality_defect ADD CONSTRAINT IF NOT EXISTS fk_qd_station FOREIGN KEY (station_id) REFERENCES station (station_id);
ALTER TABLE quality_defect ADD CONSTRAINT IF NOT EXISTS ck_qd_status CHECK (status IN ('OPEN','DISCARDED'));

ALTER TABLE quality_occurrence ADD COLUMN IF NOT EXISTS found_at VARCHAR2(12 CHAR) DEFAULT 'PLANT' NOT NULL;
ALTER TABLE quality_occurrence ALTER COLUMN found_at DROP DEFAULT;
ALTER TABLE quality_occurrence ADD COLUMN IF NOT EXISTS root_cause VARCHAR2(2000 CHAR) DEFAULT 'Not recorded (entered before this field existed).' NOT NULL;
ALTER TABLE quality_occurrence ALTER COLUMN root_cause DROP DEFAULT;
ALTER TABLE quality_occurrence ADD COLUMN IF NOT EXISTS status VARCHAR2(12 CHAR) DEFAULT 'OPEN' NOT NULL;
ALTER TABLE quality_occurrence ADD COLUMN IF NOT EXISTS updated_by NUMBER(19);
ALTER TABLE quality_occurrence ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;
ALTER TABLE quality_occurrence ADD COLUMN IF NOT EXISTS discarded_by NUMBER(19);
ALTER TABLE quality_occurrence ADD COLUMN IF NOT EXISTS discarded_at TIMESTAMP;
ALTER TABLE quality_occurrence ADD COLUMN IF NOT EXISTS discard_note VARCHAR2(1000 CHAR);
ALTER TABLE quality_occurrence ADD CONSTRAINT IF NOT EXISTS fk_qo_updater FOREIGN KEY (updated_by) REFERENCES employee (employee_id);
ALTER TABLE quality_occurrence ADD CONSTRAINT IF NOT EXISTS fk_qo_discarder FOREIGN KEY (discarded_by) REFERENCES employee (employee_id);
ALTER TABLE quality_occurrence ADD CONSTRAINT IF NOT EXISTS ck_qo_found CHECK (found_at IN ('PLANT','SALES','CUSTOMER'));
ALTER TABLE quality_occurrence ADD CONSTRAINT IF NOT EXISTS ck_qo_status CHECK (status IN ('OPEN','DISCARDED'));

ALTER TABLE quality_picture ADD COLUMN IF NOT EXISTS removed_by NUMBER(19);
ALTER TABLE quality_picture ADD COLUMN IF NOT EXISTS removed_at TIMESTAMP;
ALTER TABLE quality_picture ADD CONSTRAINT IF NOT EXISTS fk_qp_remover FOREIGN KEY (removed_by) REFERENCES employee (employee_id);
