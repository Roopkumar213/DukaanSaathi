-- Apply once before deploying the settings service to an existing MySQL database.
-- The old app ignores these additive columns on rollback.
ALTER TABLE users
    ADD COLUMN language VARCHAR(8) NULL,
    ADD COLUMN low_stock_notif BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN payment_notif BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN khata_notif BOOLEAN NOT NULL DEFAULT TRUE;
