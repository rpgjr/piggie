-- A budget item belongs to one cutoff, so two items may share a name (for example Salary in each cutoff).
-- The unique key also served the foreign key on tracker_id, so a plain index goes in first.
CREATE INDEX ix_categories_tracker ON categories (tracker_id);

ALTER TABLE categories DROP INDEX uq_cat;
