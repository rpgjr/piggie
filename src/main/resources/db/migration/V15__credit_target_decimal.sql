-- The usage target a person keeps a credit card under can have decimals, like 7.69.
ALTER TABLE accounts MODIFY COLUMN credit_target_percent DECIMAL(5,2) UNSIGNED NULL;
