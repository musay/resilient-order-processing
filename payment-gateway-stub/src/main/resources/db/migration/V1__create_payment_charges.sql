-- Flyway migration: create payment_charges table
-- Multiple rows per orderId are allowed (each failed attempt is recorded).
-- A partial unique index ensures only one CHARGED row can exist per orderId,
-- which enforces idempotency at the DB level for successful charges only.

CREATE TABLE payment_charges (
    payment_id  VARCHAR(20)  PRIMARY KEY,
    order_id    VARCHAR(255) NOT NULL,
    customer_id VARCHAR(255) NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'CHARGED',
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_payment_charges_order_id ON payment_charges (order_id);

CREATE UNIQUE INDEX idx_payment_charges_order_charged
    ON payment_charges (order_id)
    WHERE status = 'CHARGED';
