SET FOREIGN_KEY_CHECKS=0;

SET NAMES utf8mb4;

-- One row per person. The admin creates every account; there is no registration.
CREATE TABLE users (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  username VARCHAR(30) NOT NULL,
  display_name VARCHAR(80) NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  role ENUM('ADMIN','CREATOR','VIEWER') NOT NULL DEFAULT 'CREATOR',
  status ENUM('ACTIVE','DISABLED') NOT NULL DEFAULT 'ACTIVE',
  must_change_password BOOLEAN NOT NULL DEFAULT 1,
  failed_attempts TINYINT UNSIGNED NOT NULL DEFAULT 0,
  locked_until DATETIME NULL,
  last_login_at DATETIME NULL,
  created_by BIGINT UNSIGNED NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted_at DATETIME NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_users_username (username),
  CONSTRAINT fk_users_created_by FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Login sessions; revoke one to log a device out.
CREATE TABLE refresh_tokens (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  token_hash CHAR(64) NOT NULL,
  user_agent VARCHAR(255) NULL,
  ip VARCHAR(45) NULL,
  expires_at DATETIME NOT NULL,
  revoked_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_refresh_tokens_token_hash (token_hash),
  CONSTRAINT fk_refresh_tokens_user_id FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- A Budget, Expense, Debt, Installment or Subscription tracker. One user can own many.
CREATE TABLE trackers (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  owner_id BIGINT UNSIGNED NOT NULL,
  name VARCHAR(100) NOT NULL,
  type ENUM('BUDGET','EXPENSE','DEBT','INSTALLMENT','SUBSCRIPTION') NOT NULL,
  scope ENUM('PERSONAL','SHARED') NOT NULL DEFAULT 'PERSONAL',
  cutoff_day_1 TINYINT UNSIGNED NULL,
  cutoff_day_2 TINYINT UNSIGNED NULL,
  debt_direction ENUM('I_OWE','OWED_TO_ME') NULL,
  counterparty_name VARCHAR(80) NULL,
  counterparty_user_id BIGINT UNSIGNED NULL,
  parent_tracker_id BIGINT UNSIGNED NULL,
  description VARCHAR(255) NULL,
  archived_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY ix_tracker_owner (owner_id),
  CONSTRAINT fk_trackers_owner_id FOREIGN KEY (owner_id) REFERENCES users(id),
  CONSTRAINT fk_trackers_counterparty_user_id FOREIGN KEY (counterparty_user_id) REFERENCES users(id),
  CONSTRAINT fk_trackers_parent_tracker_id FOREIGN KEY (parent_tracker_id) REFERENCES trackers(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Who can open a tracker and with what role. The owner invites existing users by username.
CREATE TABLE tracker_members (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  role ENUM('OWNER','CONTRIBUTOR','VIEWER') NOT NULL,
  invited_by BIGINT UNSIGNED NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_member (tracker_id, user_id),
  KEY ix_member_user (user_id),
  CONSTRAINT fk_tracker_members_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_tracker_members_user_id FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_tracker_members_invited_by FOREIGN KEY (invited_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Where money sits: cash, bank, e-wallet, credit card, or the shared pool.
CREATE TABLE accounts (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  name VARCHAR(80) NOT NULL,
  type ENUM('CASH','BANK','EWALLET','CREDIT_CARD','SHARED_POOL') NOT NULL,
  opening_balance DECIMAL(14,2) NOT NULL DEFAULT 0.00,
  credit_limit DECIMAL(14,2) NULL,
  statement_day TINYINT UNSIGNED NULL,
  due_day TINYINT UNSIGNED NULL,
  archived_at DATETIME NULL,
  PRIMARY KEY (id),
  CONSTRAINT fk_accounts_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Your own budget sections: Savings, Expenses, Allowance, or any name you pick.
CREATE TABLE budget_sections (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  name VARCHAR(80) NOT NULL,
  kind ENUM('INCOME','SAVINGS','EXPENSE','ALLOWANCE','CUSTOM') NOT NULL,
  sort_order SMALLINT NOT NULL DEFAULT 0,
  color CHAR(7) NULL,
  archived_at DATETIME NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_section (tracker_id, name),
  CONSTRAINT fk_budget_sections_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Sections from your sheet: Savings, Expenses, Allowance, plus Income.
CREATE TABLE categories (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  name VARCHAR(80) NOT NULL,
  group_type ENUM('INCOME','SAVINGS','EXPENSE','ALLOWANCE','CUSTOM') NOT NULL,
  section_id BIGINT UNSIGNED NULL,
  source_category_id BIGINT UNSIGNED NULL,
  limit_amount DECIMAL(14,2) NULL,
  color CHAR(7) NULL,
  sort_order SMALLINT NOT NULL DEFAULT 0,
  archived_at DATETIME NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_cat (tracker_id, group_type, name),
  CONSTRAINT fk_categories_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_categories_section_id FOREIGN KEY (section_id) REFERENCES budget_sections(id),
  CONSTRAINT fk_categories_source_category_id FOREIGN KEY (source_category_id) REFERENCES categories(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Targets such as car fund. Progress is the sum of linked transactions.
CREATE TABLE savings_goals (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  name VARCHAR(100) NOT NULL,
  target_amount DECIMAL(14,2) NOT NULL,
  target_date DATE NULL,
  status ENUM('ACTIVE','REACHED','CANCELLED') NOT NULL DEFAULT 'ACTIVE',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT fk_savings_goals_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One budget per cutoff. Saving it creates the linked expense tracker.
CREATE TABLE budget_periods (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  budget_month CHAR(7) NOT NULL,
  cutoff_slot TINYINT UNSIGNED NOT NULL,
  starts_on DATE NOT NULL,
  ends_on DATE NOT NULL,
  status ENUM('DRAFT','SAVED') NOT NULL DEFAULT 'DRAFT',
  expense_tracker_id BIGINT UNSIGNED NULL,
  saved_at DATETIME NULL,
  saved_by BIGINT UNSIGNED NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_budget_periods_expense_tracker_id (expense_tracker_id),
  UNIQUE KEY uq_period (tracker_id, budget_month, cutoff_slot),
  CONSTRAINT fk_budget_periods_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_budget_periods_expense_tracker_id FOREIGN KEY (expense_tracker_id) REFERENCES trackers(id),
  CONSTRAINT fk_budget_periods_saved_by FOREIGN KEY (saved_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Planned amount per item for one cutoff. Becomes the item limit in the expense tracker.
CREATE TABLE budget_lines (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  period_id BIGINT UNSIGNED NOT NULL,
  category_id BIGINT UNSIGNED NOT NULL,
  planned_amount DECIMAL(14,2) NOT NULL,
  note VARCHAR(255) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_line (period_id, category_id),
  CONSTRAINT fk_budget_lines_period_id FOREIGN KEY (period_id) REFERENCES budget_periods(id) ON DELETE CASCADE,
  CONSTRAINT fk_budget_lines_category_id FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- A purchase paid in parts. Personal or shared.
CREATE TABLE installment_plans (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  account_id BIGINT UNSIGNED NOT NULL,
  category_id BIGINT UNSIGNED NULL,
  name VARCHAR(100) NOT NULL,
  merchant VARCHAR(100) NULL,
  scope ENUM('PERSONAL','SHARED') NOT NULL,
  total_amount DECIMAL(14,2) NOT NULL,
  down_payment DECIMAL(14,2) NOT NULL DEFAULT 0.00,
  interest_rate DECIMAL(5,2) NOT NULL DEFAULT 0.00,
  term_months SMALLINT UNSIGNED NOT NULL,
  monthly_amount DECIMAL(14,2) NOT NULL,
  start_date DATE NOT NULL,
  due_day TINYINT UNSIGNED NOT NULL,
  cutoff_slot TINYINT UNSIGNED NULL,
  spend_type ENUM('NEED','WANT') NULL,
  status ENUM('ACTIVE','COMPLETED','CANCELLED') NOT NULL DEFAULT 'ACTIVE',
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT fk_installment_plans_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_installment_plans_account_id FOREIGN KEY (account_id) REFERENCES accounts(id),
  CONSTRAINT fk_installment_plans_category_id FOREIGN KEY (category_id) REFERENCES categories(id),
  CONSTRAINT fk_installment_plans_created_by FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- The generated schedule: one row per month of a plan.
CREATE TABLE installment_payments (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  plan_id BIGINT UNSIGNED NOT NULL,
  seq_no SMALLINT UNSIGNED NOT NULL,
  due_date DATE NOT NULL,
  amount_due DECIMAL(14,2) NOT NULL,
  amount_paid DECIMAL(14,2) NOT NULL DEFAULT 0.00,
  paid_on DATE NULL,
  status ENUM('PENDING','PAID','OVERDUE','SKIPPED') NOT NULL DEFAULT 'PENDING',
  paid_by BIGINT UNSIGNED NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_plan_seq (plan_id, seq_no),
  KEY ix_pay_due (due_date, status),
  CONSTRAINT fk_installment_payments_plan_id FOREIGN KEY (plan_id) REFERENCES installment_plans(id) ON DELETE CASCADE,
  CONSTRAINT fk_installment_payments_paid_by FOREIGN KEY (paid_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- How a shared plan is split between members.
CREATE TABLE installment_shares (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  plan_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  share_type ENUM('PERCENT','FIXED') NOT NULL,
  share_value DECIMAL(10,2) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_share (plan_id, user_id),
  CONSTRAINT fk_installment_shares_plan_id FOREIGN KEY (plan_id) REFERENCES installment_plans(id) ON DELETE CASCADE,
  CONSTRAINT fk_installment_shares_user_id FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- The ledger. Every peso in or out is one row here.
CREATE TABLE transactions (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  account_id BIGINT UNSIGNED NOT NULL,
  to_account_id BIGINT UNSIGNED NULL,
  category_id BIGINT UNSIGNED NULL,
  goal_id BIGINT UNSIGNED NULL,
  installment_payment_id BIGINT UNSIGNED NULL,
  type ENUM('INCOME','EXPENSE','TRANSFER','REIMBURSEMENT') NOT NULL,
  amount DECIMAL(14,2) NOT NULL,
  txn_date DATE NOT NULL,
  cutoff_slot TINYINT UNSIGNED NULL,
  description VARCHAR(255) NULL,
  note TEXT NULL,
  is_bad_choice BOOLEAN NOT NULL DEFAULT 0,
  spend_type ENUM('NEED','WANT') NULL,
  paid_by BIGINT UNSIGNED NULL,
  reimbursement_status ENUM('NOT_NEEDED','PENDING','PARTIAL','REIMBURSED') NOT NULL DEFAULT 'NOT_NEEDED',
  reimbursed_amount DECIMAL(14,2) NOT NULL DEFAULT 0.00,
  created_by BIGINT UNSIGNED NOT NULL,
  updated_by BIGINT UNSIGNED NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted_at DATETIME NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_transactions_installment_payment_id (installment_payment_id),
  KEY ix_txn_date (tracker_id, txn_date),
  KEY ix_txn_cat (tracker_id, category_id, txn_date),
  CHECK (amount > 0),
  CONSTRAINT fk_transactions_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_transactions_account_id FOREIGN KEY (account_id) REFERENCES accounts(id),
  CONSTRAINT fk_transactions_to_account_id FOREIGN KEY (to_account_id) REFERENCES accounts(id),
  CONSTRAINT fk_transactions_category_id FOREIGN KEY (category_id) REFERENCES categories(id),
  CONSTRAINT fk_transactions_goal_id FOREIGN KEY (goal_id) REFERENCES savings_goals(id),
  CONSTRAINT fk_transactions_installment_payment_id FOREIGN KEY (installment_payment_id) REFERENCES installment_payments(id),
  CONSTRAINT fk_transactions_paid_by FOREIGN KEY (paid_by) REFERENCES users(id),
  CONSTRAINT fk_transactions_created_by FOREIGN KEY (created_by) REFERENCES users(id),
  CONSTRAINT fk_transactions_updated_by FOREIGN KEY (updated_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- How one payout is split across expenses, so a payback can be partial (Ana gets 250 of a 500 item) or cover several items.
CREATE TABLE reimbursement_allocations (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  payout_txn_id BIGINT UNSIGNED NOT NULL,
  expense_txn_id BIGINT UNSIGNED NOT NULL,
  amount DECIMAL(14,2) NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_alloc (payout_txn_id, expense_txn_id),
  CHECK (amount > 0),
  CONSTRAINT fk_reimbursement_allocations_payout_txn_id FOREIGN KEY (payout_txn_id) REFERENCES transactions(id) ON DELETE CASCADE,
  CONSTRAINT fk_reimbursement_allocations_expense_txn_id FOREIGN KEY (expense_txn_id) REFERENCES transactions(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Repeating items that a daily job posts as transactions.
CREATE TABLE recurring_rules (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  account_id BIGINT UNSIGNED NOT NULL,
  category_id BIGINT UNSIGNED NULL,
  type ENUM('INCOME','EXPENSE') NOT NULL,
  amount DECIMAL(14,2) NOT NULL,
  description VARCHAR(255) NOT NULL,
  frequency ENUM('WEEKLY','MONTHLY','CUTOFF_1','CUTOFF_2') NOT NULL,
  next_run_date DATE NOT NULL,
  spend_type ENUM('NEED','WANT') NULL,
  end_date DATE NULL,
  active BOOLEAN NOT NULL DEFAULT 1,
  created_by BIGINT UNSIGNED NOT NULL,
  PRIMARY KEY (id),
  KEY ix_rec_next (active, next_run_date),
  CONSTRAINT fk_recurring_rules_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_recurring_rules_account_id FOREIGN KEY (account_id) REFERENCES accounts(id),
  CONSTRAINT fk_recurring_rules_category_id FOREIGN KEY (category_id) REFERENCES categories(id),
  CONSTRAINT fk_recurring_rules_created_by FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Monthly credit card statement balance. Payments are TRANSFER transactions to the card.
CREATE TABLE card_statements (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  account_id BIGINT UNSIGNED NOT NULL,
  statement_month CHAR(7) NOT NULL,
  statement_balance DECIMAL(14,2) NOT NULL,
  due_date DATE NULL,
  status ENUM('OPEN','PAID') NOT NULL DEFAULT 'OPEN',
  PRIMARY KEY (id),
  UNIQUE KEY uq_stmt (account_id, statement_month),
  CONSTRAINT fk_card_statements_account_id FOREIGN KEY (account_id) REFERENCES accounts(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Recurring services such as Netflix or Spotify. Lives in a SUBSCRIPTION tracker, personal or shared.
CREATE TABLE subscriptions (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  account_id BIGINT UNSIGNED NULL,
  category_id BIGINT UNSIGNED NULL,
  name VARCHAR(100) NOT NULL,
  amount DECIMAL(14,2) NOT NULL,
  billing_cycle ENUM('WEEKLY','MONTHLY','YEARLY') NOT NULL DEFAULT 'MONTHLY',
  next_due_date DATE NOT NULL,
  cutoff_slot TINYINT UNSIGNED NULL,
  spend_type ENUM('NEED','WANT') NULL,
  paid_by BIGINT UNSIGNED NULL,
  status ENUM('ACTIVE','PAUSED','CANCELLED') NOT NULL DEFAULT 'ACTIVE',
  started_on DATE NOT NULL,
  cancelled_on DATE NULL,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY ix_sub_due (status, next_due_date),
  CHECK (amount > 0),
  CONSTRAINT fk_subscriptions_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_subscriptions_account_id FOREIGN KEY (account_id) REFERENCES accounts(id),
  CONSTRAINT fk_subscriptions_category_id FOREIGN KEY (category_id) REFERENCES categories(id),
  CONSTRAINT fk_subscriptions_paid_by FOREIGN KEY (paid_by) REFERENCES users(id),
  CONSTRAINT fk_subscriptions_created_by FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Who changed what. Powers the activity feed.
CREATE TABLE activity_log (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  entity_type VARCHAR(40) NOT NULL,
  entity_id BIGINT UNSIGNED NOT NULL,
  action ENUM('CREATE','UPDATE','DELETE','RESTORE') NOT NULL,
  before_json JSON NULL,
  after_json JSON NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY ix_act (tracker_id, created_at),
  CONSTRAINT fk_activity_log_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_activity_log_user_id FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Summary tiles on a tracker page. Each person arranges their own, per tracker.
CREATE TABLE dashboard_widgets (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  widget_type ENUM('INCOME','SAVINGS','EXPENSES','ALLOWANCE','EXCESS','BAD_CHOICES','CARD_BALANCE','ALL_CARDS_BALANCE','INSTALLMENTS_DUE','GOAL_PROGRESS') NOT NULL,
  account_id BIGINT UNSIGNED NULL,
  goal_id BIGINT UNSIGNED NULL,
  label VARCHAR(60) NULL,
  sort_order SMALLINT NOT NULL DEFAULT 0,
  visible BOOLEAN NOT NULL DEFAULT 1,
  PRIMARY KEY (id),
  KEY ix_widget_user (tracker_id, user_id, sort_order),
  CONSTRAINT fk_dashboard_widgets_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_dashboard_widgets_user_id FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_dashboard_widgets_account_id FOREIGN KEY (account_id) REFERENCES accounts(id),
  CONSTRAINT fk_dashboard_widgets_goal_id FOREIGN KEY (goal_id) REFERENCES savings_goals(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One IOU line in a DEBT tracker: something borrowed or lent.
CREATE TABLE debt_entries (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  tracker_id BIGINT UNSIGNED NOT NULL,
  title VARCHAR(120) NOT NULL,
  amount DECIMAL(14,2) NOT NULL,
  amount_paid DECIMAL(14,2) NOT NULL DEFAULT 0.00,
  entry_date DATE NOT NULL,
  due_date DATE NULL,
  status ENUM('UNPAID','PARTIAL','PAID','CANCELLED') NOT NULL DEFAULT 'UNPAID',
  paid_on DATE NULL,
  note TEXT NULL,
  created_by BIGINT UNSIGNED NOT NULL,
  updated_by BIGINT UNSIGNED NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted_at DATETIME NULL,
  PRIMARY KEY (id),
  KEY ix_debt_status (tracker_id, status, due_date),
  CHECK (amount > 0),
  CONSTRAINT fk_debt_entries_tracker_id FOREIGN KEY (tracker_id) REFERENCES trackers(id) ON DELETE CASCADE,
  CONSTRAINT fk_debt_entries_created_by FOREIGN KEY (created_by) REFERENCES users(id),
  CONSTRAINT fk_debt_entries_updated_by FOREIGN KEY (updated_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Payments against an IOU. Mark paid creates one for the remaining balance.
CREATE TABLE debt_payments (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  entry_id BIGINT UNSIGNED NOT NULL,
  amount DECIMAL(14,2) NOT NULL,
  paid_on DATE NOT NULL,
  note VARCHAR(255) NULL,
  recorded_by BIGINT UNSIGNED NOT NULL,
  voided_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY ix_debtpay_entry (entry_id, paid_on),
  CHECK (amount > 0),
  CONSTRAINT fk_debt_payments_entry_id FOREIGN KEY (entry_id) REFERENCES debt_entries(id) ON DELETE CASCADE,
  CONSTRAINT fk_debt_payments_recorded_by FOREIGN KEY (recorded_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;


SET FOREIGN_KEY_CHECKS=1;
