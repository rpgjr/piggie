-- An expense can say what it was paid with: a card of the budget, or cash when left empty.
ALTER TABLE transactions ADD COLUMN paid_with_account_id BIGINT UNSIGNED NULL;
ALTER TABLE transactions ADD CONSTRAINT fk_transactions_paid_with_account_id FOREIGN KEY (paid_with_account_id) REFERENCES accounts(id);
-- A credit card is kept under this share of its limit (30 by default). credit_limit already exists.
ALTER TABLE accounts ADD COLUMN credit_target_percent TINYINT UNSIGNED NULL;
