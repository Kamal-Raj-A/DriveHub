ALTER TABLE payment_orders
    ADD COLUMN next_check_at DATETIME(6) DEFAULT CURRENT_TIMESTAMP(6),
    ADD COLUMN check_count INT NOT NULL DEFAULT 0,
    ADD INDEX ix_payment_poll (next_check_at, id);
