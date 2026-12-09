-- A removed section keeps its row (archived_at), so its name must not block adding a section with the same name again.
-- Only active sections are unique per name: active_name is NULL once archived, and NULLs never collide.
ALTER TABLE budget_sections ADD COLUMN active_name VARCHAR(80) GENERATED ALWAYS AS (IF(archived_at IS NULL, name, NULL)) VIRTUAL;
ALTER TABLE budget_sections ADD UNIQUE KEY uq_section_active (tracker_id, active_name);
ALTER TABLE budget_sections DROP INDEX uq_section;
