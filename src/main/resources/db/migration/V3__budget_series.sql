-- A budget that repeats: "from this month on, every cutoff looks like this" with no end date. Nothing is stored per future
-- month. The items below are a snapshot, and each cutoff gets its own copy when its month comes up (or when it is opened).
CREATE TABLE budget_series (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  slot_mode ENUM('BOTH','FIRST','SECOND') NOT NULL,
  start_month CHAR(7) NOT NULL,
  publish BOOLEAN NOT NULL DEFAULT 1,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  stopped_at DATETIME NULL,
  PRIMARY KEY (id),
  KEY ix_series_tracker (tracker_id, stopped_at),
  CONSTRAINT fk_budget_series_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_budget_series_created_by FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE budget_series_items (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  series_id BIGINT UNSIGNED NOT NULL,
  section_id BIGINT UNSIGNED NOT NULL,
  name VARCHAR(80) NOT NULL,
  planned_amount DECIMAL(14,2) NOT NULL,
  PRIMARY KEY (id),
  KEY ix_series_items_series (series_id),
  CONSTRAINT fk_budget_series_items_series_id FOREIGN KEY (series_id) REFERENCES budget_series(id) ON DELETE CASCADE,
  CONSTRAINT fk_budget_series_items_section_id FOREIGN KEY (section_id) REFERENCES budget_sections(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE budget_periods ADD COLUMN series_id BIGINT UNSIGNED NULL;
