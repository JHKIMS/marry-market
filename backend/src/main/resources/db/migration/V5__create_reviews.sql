CREATE TABLE review (
    id uuid PRIMARY KEY,
    product_id bigint NOT NULL REFERENCES product (id),
    customer_id uuid NOT NULL,
    rating integer NOT NULL CHECK (rating BETWEEN 1 AND 5),
    content text NOT NULL CHECK (char_length(content) BETWEEN 1 AND 2000),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (product_id, customer_id)
);

CREATE INDEX review_product_history_idx ON review (product_id, created_at DESC, id DESC);
CREATE INDEX shipping_order_customer_product_idx ON shipping_order (customer_id, product_id);
CREATE INDEX reservation_customer_product_review_idx ON reservation (customer_id, product_id, ends_at)
    WHERE status = 'CONFIRMED';
