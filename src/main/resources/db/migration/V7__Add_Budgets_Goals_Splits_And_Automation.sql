ALTER TABLE users
ADD COLUMN IF NOT EXISTS budget_alerts_enabled BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN IF NOT EXISTS subscription_reminders_enabled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE category
ADD COLUMN IF NOT EXISTS monthly_budget INTEGER,
ADD COLUMN IF NOT EXISTS alert_sent_pct INTEGER NOT NULL DEFAULT 0;

ALTER TABLE expense
ADD COLUMN IF NOT EXISTS reimbursable_amount INTEGER NOT NULL DEFAULT 0,
ADD COLUMN IF NOT EXISTS reimbursed BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN IF NOT EXISTS reimbursed_date VARCHAR(20);

CREATE TABLE IF NOT EXISTS savings_goals (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    target_amount INTEGER NOT NULL,
    target_date VARCHAR(20),
    notes VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_saving_goal_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_saving_goals_user ON savings_goals(user_id);

ALTER TABLE saving
ADD COLUMN IF NOT EXISTS saving_goal_id BIGINT;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_saving_goal'
    ) THEN
        ALTER TABLE saving
        ADD CONSTRAINT fk_saving_goal
        FOREIGN KEY (saving_goal_id) REFERENCES savings_goals(id) ON DELETE SET NULL;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_saving_goal_id ON saving(saving_goal_id);

ALTER TABLE subscription
ADD COLUMN IF NOT EXISTS auto_log BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN IF NOT EXISTS reminder_email_enabled BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN IF NOT EXISTS last_reminder_cycle VARCHAR(20),
ADD COLUMN IF NOT EXISTS credit_card_id BIGINT;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_subscription_credit_card'
    ) THEN
        ALTER TABLE subscription
        ADD CONSTRAINT fk_subscription_credit_card
        FOREIGN KEY (credit_card_id) REFERENCES credit_cards(id) ON DELETE SET NULL;
    END IF;
END $$;
