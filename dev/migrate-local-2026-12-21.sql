-- Local development database only (H2, MySQL mode). 2026-12-21 (owner): "Remember me" sign-in for one day.
-- Back up first: BACKUP TO 'C:/Users/user/aspire-dev/backups/aspirelocal-2026-12-21-before-remember-me.zip';
CREATE TABLE IF NOT EXISTS remember_token (
    token_hash   VARCHAR(64)   NOT NULL,
    employee_id  BIGINT        NOT NULL,
    created_at   DATETIME(6)   DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,
    expires_at   DATETIME(6)   NOT NULL,
    CONSTRAINT pk_remember_token PRIMARY KEY (token_hash),
    CONSTRAINT fk_remember_emp FOREIGN KEY (employee_id) REFERENCES hr_common.employee (employee_id)
);
CREATE INDEX IF NOT EXISTS ix_remember_emp ON remember_token (employee_id);
