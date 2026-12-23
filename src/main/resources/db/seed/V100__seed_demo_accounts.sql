-- Demo data, loaded only with the "dev" Spring profile. Amounts are in paise (1 INR = 100).
INSERT INTO accounts (id, owner_name, balance) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'Alice Sharma', 500000),
    ('a0000000-0000-4000-8000-000000000002', 'Bob Mehta', 250000),
    ('a0000000-0000-4000-8000-000000000003', 'Chitra Rao', 100000);

INSERT INTO ledger_entries (id, account_id, direction, amount, balance_after, description)
SELECT gen_random_uuid(), id, 'CREDIT', balance, balance, 'Seed deposit'
FROM accounts
WHERE id IN ('a0000000-0000-4000-8000-000000000001',
             'a0000000-0000-4000-8000-000000000002',
             'a0000000-0000-4000-8000-000000000003');
