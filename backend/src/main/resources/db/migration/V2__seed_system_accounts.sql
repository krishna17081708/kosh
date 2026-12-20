-- System accounts (docs/PLAN.md §4). Reference data that every environment needs,
-- so it is created by a migration: exactly once, in order, recorded in flyway_schema_history.

INSERT INTO accounts (user_id, account_type, balance, status, created_at)
VALUES (NULL, 'SYSTEM_FUNDING', 0.00, 'ACTIVE', UTC_TIMESTAMP(6)),
       (NULL, 'SYSTEM_HOLD',    0.00, 'ACTIVE', UTC_TIMESTAMP(6));

-- At most ONE account of each system type, enforced by MySQL itself.
-- A plain UNIQUE(account_type) is impossible: many rows share 'USER_WALLET'.
-- This functional index (MySQL 8.0.13+) indexes the type only for system accounts; for wallets the
-- expression is NULL, and a UNIQUE index allows any number of NULLs.
CREATE UNIQUE INDEX uk_accounts_one_per_system_type
    ON accounts ((CASE WHEN account_type <> 'USER_WALLET' THEN account_type END));
