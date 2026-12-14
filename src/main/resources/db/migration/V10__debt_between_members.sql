-- A debt in a shared tracker says who lent the money and who owes it. Older debts have neither.
ALTER TABLE debt_entries ADD COLUMN lender_id BIGINT UNSIGNED NULL;
ALTER TABLE debt_entries ADD COLUMN borrower_id BIGINT UNSIGNED NULL;
ALTER TABLE debt_entries ADD CONSTRAINT fk_debt_entries_lender_id FOREIGN KEY (lender_id) REFERENCES users(id);
ALTER TABLE debt_entries ADD CONSTRAINT fk_debt_entries_borrower_id FOREIGN KEY (borrower_id) REFERENCES users(id);
