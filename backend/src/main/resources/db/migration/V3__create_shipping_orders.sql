CREATE TABLE shipping_order (
    id uuid PRIMARY KEY,
    customer_id uuid NOT NULL,
    product_id bigint NOT NULL REFERENCES shipping_stock (product_id),
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 100),
    total bigint NOT NULL CHECK (total BETWEEN 0 AND 100000000),
    price_snapshot jsonb NOT NULL CHECK (jsonb_typeof(price_snapshot) = 'object'),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (customer_id, id)
);

CREATE INDEX shipping_order_customer_history_idx
    ON shipping_order (customer_id, created_at DESC, id DESC);

CREATE TABLE shipping_order_request (
    customer_id uuid NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    request_fingerprint char(64) NOT NULL,
    order_id uuid NOT NULL UNIQUE,
    PRIMARY KEY (customer_id, idempotency_key),
    FOREIGN KEY (customer_id, order_id) REFERENCES shipping_order (customer_id, id)
        DEFERRABLE INITIALLY DEFERRED
);
