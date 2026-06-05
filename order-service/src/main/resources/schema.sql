CREATE TABLE IF NOT EXISTS orders (
    id              UUID            NOT NULL,
    customer_id     VARCHAR(255)    NOT NULL,
    status          VARCHAR(50)     NOT NULL,
    total_amount    DECIMAL(19, 4)  NOT NULL,
    reservation_id  VARCHAR(255),
    payment_id      VARCHAR(255),
    failure_reason  TEXT,
    created_at      TIMESTAMP       NOT NULL,
    updated_at      TIMESTAMP       NOT NULL,
    CONSTRAINT pk_orders PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS order_items (
    order_id        UUID            NOT NULL,
    product_id      VARCHAR(255)    NOT NULL,
    product_name    VARCHAR(255)    NOT NULL,
    quantity        INTEGER         NOT NULL,
    unit_price      DECIMAL(19, 4)  NOT NULL,
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id)
);

-- Outbox events table
-- At the heart of the Transactional Outbox pattern.
-- Events here are written atomically with order state changes.
-- The OutboxPublisher polls this table and marks events as PUBLISHED.
CREATE TABLE IF NOT EXISTS outbox_events (
    id              UUID            NOT NULL,
    aggregate_id    VARCHAR(255)    NOT NULL,
    aggregate_type  VARCHAR(100)    NOT NULL,
    event_type      VARCHAR(100)    NOT NULL,
    payload         TEXT            NOT NULL,
    status          VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    retry_count     INTEGER         NOT NULL DEFAULT 0,
    created_at      TIMESTAMP       NOT NULL,
    published_at    TIMESTAMP,
    CONSTRAINT pk_outbox_events PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_outbox_status ON outbox_events (status);

CREATE INDEX IF NOT EXISTS idx_outbox_aggregate ON outbox_events (aggregate_type, aggregate_id);
