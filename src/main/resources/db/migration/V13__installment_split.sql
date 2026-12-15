-- A shared plan can split every month between its members. Each member then marks their own part paid.
ALTER TABLE installment_plans ADD COLUMN is_split BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE installment_payment_shares (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  payment_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  amount_due DECIMAL(14,2) NOT NULL,
  paid_on DATE NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_pay_share (payment_id, user_id),
  CONSTRAINT fk_pay_shares_payment_id FOREIGN KEY (payment_id) REFERENCES installment_payments(id) ON DELETE CASCADE,
  CONSTRAINT fk_pay_shares_user_id FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
