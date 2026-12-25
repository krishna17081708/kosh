-- Audit trail for admin freeze / unfreeze (security review 2026-12-25, finding #2).
-- Append-only: the application only INSERTs here. One row per real status change, with who and when.
CREATE TABLE account_status_changes (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    account_id  BIGINT      NOT NULL,
    old_status  VARCHAR(20) NOT NULL,
    new_status  VARCHAR(20) NOT NULL,
    changed_by  BIGINT      NOT NULL,             -- the admin's user id, taken from the verified JWT
    changed_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_status_change_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT fk_status_change_admin FOREIGN KEY (changed_by) REFERENCES users (id),
    CONSTRAINT ck_status_change_old CHECK (old_status IN ('ACTIVE', 'FROZEN')),
    CONSTRAINT ck_status_change_new CHECK (new_status IN ('ACTIVE', 'FROZEN')),
    CONSTRAINT ck_status_change_differs CHECK (old_status <> new_status),
    INDEX idx_status_change_account (account_id, changed_at)
);
