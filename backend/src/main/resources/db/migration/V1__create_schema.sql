-- Kosh schema v1 (docs/PLAN.md §4).
-- Conventions:
--   * money      DECIMAL(19,2), never FLOAT/DOUBLE
--   * timestamps DATETIME(6) stored in UTC (microsecond precision)
--   * enums      VARCHAR + CHECK instead of MySQL ENUM, so adding a value is a cheap migration
--   * the database enforces the rules it can (CHECK, UNIQUE, FK) as a second line of defense

CREATE TABLE users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    full_name     VARCHAR(100) NOT NULL,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_role CHECK (role IN ('USER', 'ADMIN'))
);

CREATE TABLE accounts (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    user_id      BIGINT        NULL,              -- NULL for system accounts
    account_type VARCHAR(20)   NOT NULL,
    balance      DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    status       VARCHAR(20)   NOT NULL,
    created_at   DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_accounts_user UNIQUE (user_id),                 -- one wallet per user
    CONSTRAINT fk_accounts_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_accounts_type CHECK (account_type IN ('USER_WALLET', 'SYSTEM_FUNDING', 'SYSTEM_HOLD')),
    CONSTRAINT ck_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN')),
    -- a wallet belongs to a user; a system account belongs to nobody
    CONSTRAINT ck_accounts_owner CHECK ((account_type = 'USER_WALLET') = (user_id IS NOT NULL)),
    -- user wallets can never go negative; SYSTEM_FUNDING legitimately does
    CONSTRAINT ck_accounts_wallet_non_negative CHECK (account_type <> 'USER_WALLET' OR balance >= 0)
);

CREATE TABLE transactions (
    id                     BIGINT        NOT NULL AUTO_INCREMENT,
    reference              VARCHAR(40)   NOT NULL,   -- public id, e.g. KSH-<uuid>
    initiator_user_id      BIGINT        NULL,       -- NULL when created by the system (expiry refunds)
    idempotency_key        VARCHAR(64)   NULL,
    request_fingerprint    CHAR(64)      NULL,       -- SHA-256 hex of recipient + amount + note
    type                   VARCHAR(20)   NOT NULL,
    status                 VARCHAR(20)   NOT NULL,
    amount                 DECIMAL(19,2) NOT NULL,
    from_account_id        BIGINT        NOT NULL,
    to_account_id          BIGINT        NOT NULL,
    note                   VARCHAR(140)  NULL,
    category               VARCHAR(20)   NULL,
    related_transaction_id BIGINT        NULL,       -- HOLD_RELEASE / HOLD_REFUND point to the held transfer
    created_at             DATETIME(6)   NOT NULL,
    resolved_at            DATETIME(6)   NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_transactions_reference UNIQUE (reference),
    -- the real idempotency guarantee (D4); MySQL allows many rows where either column is NULL
    CONSTRAINT uk_transactions_idempotency UNIQUE (initiator_user_id, idempotency_key),
    CONSTRAINT fk_transactions_initiator FOREIGN KEY (initiator_user_id) REFERENCES users (id),
    CONSTRAINT fk_transactions_from FOREIGN KEY (from_account_id) REFERENCES accounts (id),
    CONSTRAINT fk_transactions_to FOREIGN KEY (to_account_id) REFERENCES accounts (id),
    CONSTRAINT fk_transactions_related FOREIGN KEY (related_transaction_id) REFERENCES transactions (id),
    CONSTRAINT ck_transactions_type CHECK (type IN ('TOPUP', 'TRANSFER', 'HOLD_RELEASE', 'HOLD_REFUND')),
    CONSTRAINT ck_transactions_status CHECK (status IN ('COMPLETED', 'PENDING_REVIEW', 'BLOCKED', 'REJECTED')),
    CONSTRAINT ck_transactions_amount CHECK (amount > 0),
    CONSTRAINT ck_transactions_category CHECK (category IS NULL OR category IN ('FOOD', 'TRAVEL', 'BILLS', 'SHOPPING', 'RENT', 'OTHER')),
    INDEX ix_transactions_from_created (from_account_id, created_at),   -- sender history, limits, fraud context
    INDEX ix_transactions_to_created (to_account_id, created_at),       -- receiver history
    INDEX ix_transactions_status_created (status, created_at)           -- fraud queue, hold expiry job
);

-- Append-only: the application only ever INSERTs here.
CREATE TABLE ledger_entries (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    transaction_id BIGINT        NOT NULL,
    account_id     BIGINT        NOT NULL,
    amount         DECIMAL(19,2) NOT NULL,   -- signed: negative = debit, positive = credit
    balance_after  DECIMAL(19,2) NOT NULL,
    created_at     DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_ledger_transaction FOREIGN KEY (transaction_id) REFERENCES transactions (id),
    CONSTRAINT fk_ledger_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT ck_ledger_amount_non_zero CHECK (amount <> 0),
    INDEX ix_ledger_account_created (account_id, created_at)
);

CREATE TABLE fraud_assessments (
    id               BIGINT      NOT NULL AUTO_INCREMENT,
    transaction_id   BIGINT      NOT NULL,
    score            INT         NOT NULL,
    decision         VARCHAR(10) NOT NULL,
    triggered_rules  JSON        NOT NULL,   -- [{"rule":"LARGE_AMOUNT","points":35,"detail":"..."}]
    review_outcome   VARCHAR(10) NULL,
    reviewed_by_type VARCHAR(10) NULL,
    reviewed_by      BIGINT      NULL,
    reviewed_at      DATETIME(6) NULL,
    created_at       DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_fraud_transaction UNIQUE (transaction_id),
    CONSTRAINT fk_fraud_transaction FOREIGN KEY (transaction_id) REFERENCES transactions (id),
    CONSTRAINT fk_fraud_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id),
    CONSTRAINT ck_fraud_decision CHECK (decision IN ('ALLOW', 'REVIEW', 'BLOCK')),
    CONSTRAINT ck_fraud_outcome CHECK (review_outcome IS NULL OR review_outcome IN ('APPROVED', 'REJECTED', 'EXPIRED')),
    CONSTRAINT ck_fraud_reviewer_type CHECK (reviewed_by_type IS NULL OR reviewed_by_type IN ('ADMIN', 'SYSTEM')),
    CONSTRAINT ck_fraud_score CHECK (score >= 0)
);
