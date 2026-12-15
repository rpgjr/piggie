-- The day the item was bought. It can differ from the first payment date.
ALTER TABLE installment_plans ADD COLUMN purchased_on DATE NULL;
