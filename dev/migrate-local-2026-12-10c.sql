-- Local dev database only (2026-12-10): the spinning 3D video of the part a main line makes
-- (owner: shown on the roster page over the layout picture; ADMIN uploads it on the line page).
-- Back up first (H2 BACKUP TO), then run with org.h2.tools.RunScript (MODE=Oracle in the URL).

CREATE TABLE IF NOT EXISTS line_part_video (
    line_id       NUMBER(19)     NOT NULL,
    video_data    BLOB           NOT NULL,
    byte_size     NUMBER(10)     NOT NULL,
    uploaded_by   NUMBER(19)     NOT NULL,
    uploaded_at   TIMESTAMP      NOT NULL,
    CONSTRAINT pk_line_part_video PRIMARY KEY (line_id),
    CONSTRAINT fk_part_video_line FOREIGN KEY (line_id) REFERENCES line (line_id),
    CONSTRAINT fk_part_video_by FOREIGN KEY (uploaded_by) REFERENCES employee (employee_id)
);
