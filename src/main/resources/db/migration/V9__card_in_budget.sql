-- A card counted in the balance can also be shown in the budget's summary.
ALTER TABLE accounts ADD COLUMN include_in_budget BOOLEAN NOT NULL DEFAULT 0;
