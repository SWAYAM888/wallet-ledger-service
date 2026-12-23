CREATE TABLE transfers (
    id               UUID        PRIMARY KEY,
    from_account_id  UUID        NOT NULL REFERENCES accounts (id),
    to_account_id    UUID        NOT NULL REFERENCES accounts (id),
    amount           BIGINT      NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_transfers_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_transfers_distinct_accounts CHECK (from_account_id <> to_account_id)
);

CREATE INDEX idx_transfers_from_account ON transfers (from_account_id);
CREATE INDEX idx_transfers_to_account ON transfers (to_account_id);

CREATE TABLE ledger_entries (
    id             UUID         PRIMARY KEY,
    account_id     UUID         NOT NULL REFERENCES accounts (id),
    transfer_id    UUID         REFERENCES transfers (id),
    direction      VARCHAR(6)   NOT NULL,
    amount         BIGINT       NOT NULL,
    balance_after  BIGINT       NOT NULL,
    description    VARCHAR(200),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_ledger_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_ledger_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_ledger_balance_after_non_negative CHECK (balance_after >= 0)
);

CREATE INDEX idx_ledger_account_created ON ledger_entries (account_id, created_at DESC);
CREATE INDEX idx_ledger_transfer ON ledger_entries (transfer_id);

-- The ledger is append-only: history can never be edited or deleted.
CREATE FUNCTION prevent_ledger_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_append_only
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION prevent_ledger_mutation();
