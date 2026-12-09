-- A budget is made per cutoff (two a month) or monthly (one a month). Every budget so far is per cutoff.
ALTER TABLE trackers ADD COLUMN cadence ENUM('CUTOFF','MONTHLY') NOT NULL DEFAULT 'CUTOFF';
