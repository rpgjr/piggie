-- The whole bill a debt was split from, kept for history. amount stays what is owed.
ALTER TABLE debt_entries ADD COLUMN total_amount DECIMAL(14,2) NULL;
