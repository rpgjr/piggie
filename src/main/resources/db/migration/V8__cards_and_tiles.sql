-- A card or wallet in a Budget tracker can have its balance counted as money in.
ALTER TABLE accounts ADD COLUMN include_in_income BOOLEAN NOT NULL DEFAULT 0;
