-- A budget has one expense tracker for all its cutoffs, found through trackers.parent_tracker_id. The per-cutoff link goes.
ALTER TABLE budget_periods DROP FOREIGN KEY fk_budget_periods_expense_tracker_id;
ALTER TABLE budget_periods DROP COLUMN expense_tracker_id;

-- An income item added by logging money in. It goes away again when its last entry is deleted.
ALTER TABLE budget_lines ADD COLUMN auto_added TINYINT(1) NOT NULL DEFAULT 0;
