CREATE TABLE IF NOT EXISTS credit_cards (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    bank_name VARCHAR(100),
    last4_digits VARCHAR(4),
    credit_limit INTEGER,
    billing_cycle_day INTEGER NOT NULL DEFAULT 31,
    due_day INTEGER NOT NULL DEFAULT 15,
    auto_settle BOOLEAN NOT NULL DEFAULT FALSE,
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_credit_card_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_credit_cards_user ON credit_cards(user_id, archived);

ALTER TABLE expense
ADD COLUMN IF NOT EXISTS payment_mode VARCHAR(20) NOT NULL DEFAULT 'BANK',
ADD COLUMN IF NOT EXISTS credit_card_id BIGINT;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_expense_credit_card'
    ) THEN
        ALTER TABLE expense
        ADD CONSTRAINT fk_expense_credit_card
        FOREIGN KEY (credit_card_id) REFERENCES credit_cards(id) ON DELETE SET NULL;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_expense_user_card ON expense(user_id, credit_card_id);

CREATE TABLE IF NOT EXISTS credit_card_payments (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    credit_card_id BIGINT NOT NULL,
    month_id BIGINT NOT NULL,
    amount_paid INTEGER NOT NULL,
    statement_credit_amount INTEGER NOT NULL DEFAULT 0,
    payment_date VARCHAR(20) NOT NULL,
    statement_cycle_key VARCHAR(20),
    auto_settled BOOLEAN NOT NULL DEFAULT FALSE,
    note VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_cc_payment_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_cc_payment_card FOREIGN KEY (credit_card_id) REFERENCES credit_cards(id) ON DELETE CASCADE,
    CONSTRAINT fk_cc_payment_month FOREIGN KEY (month_id) REFERENCES month(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_cc_payment_user_month ON credit_card_payments(user_id, month_id);
CREATE INDEX IF NOT EXISTS idx_cc_payment_card_cycle ON credit_card_payments(credit_card_id, statement_cycle_key);
