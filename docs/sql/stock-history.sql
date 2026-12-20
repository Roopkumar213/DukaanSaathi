-- Apply once before deploying stock history on an existing MySQL database.
-- Historical rows stay null. Older application versions ignore these columns.
ALTER TABLE inventory_transactions
    ADD COLUMN actor_id VARCHAR(255) NULL,
    ADD COLUMN stock_unit VARCHAR(255) NULL;
