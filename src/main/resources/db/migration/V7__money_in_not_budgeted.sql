-- Money in is no longer budgeted: a budget shows what was received. Planned income goes away, and the Expense tracker's
-- income categories become standalone, so the entries logged on them stay.
UPDATE categories copy JOIN categories item ON copy.source_category_id = item.id SET copy.source_category_id = NULL
WHERE item.group_type = 'INCOME';
DELETE FROM budget_lines WHERE category_id IN (SELECT id FROM (SELECT id FROM categories WHERE group_type = 'INCOME' AND section_id IS NOT NULL) x);
DELETE FROM budget_series_items WHERE section_id IN (SELECT id FROM (SELECT id FROM budget_sections WHERE kind = 'INCOME') x);
UPDATE categories SET archived_at = NOW() WHERE group_type = 'INCOME' AND section_id IS NOT NULL AND archived_at IS NULL;
