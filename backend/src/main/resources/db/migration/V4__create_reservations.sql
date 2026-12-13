CREATE TABLE reservation_slot (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id bigint NOT NULL,
    product_type varchar(16) NOT NULL DEFAULT 'RESERVATION' CHECK (product_type = 'RESERVATION'),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    capacity integer NOT NULL CHECK (capacity > 0),
    remaining_quantity integer NOT NULL CHECK (remaining_quantity BETWEEN 0 AND capacity),
    CHECK (starts_at < ends_at),
    UNIQUE (product_id, starts_at),
    UNIQUE (product_id, id),
    FOREIGN KEY (product_id, product_type) REFERENCES product (id, type)
);

CREATE TABLE reservation (
    id uuid PRIMARY KEY,
    customer_id uuid NOT NULL,
    product_id bigint NOT NULL,
    slot_id bigint NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 100),
    total bigint NOT NULL CHECK (total BETWEEN 0 AND 100000000),
    price_snapshot jsonb NOT NULL CHECK (jsonb_typeof(price_snapshot) = 'object'),
    status varchar(16) NOT NULL DEFAULT 'CONFIRMED' CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    cancelled_at timestamptz,
    CHECK (starts_at < ends_at),
    CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)),
    UNIQUE (customer_id, id),
    FOREIGN KEY (product_id, slot_id) REFERENCES reservation_slot (product_id, id)
);

CREATE INDEX reservation_customer_history_idx ON reservation (customer_id, created_at DESC, id DESC);

CREATE TABLE reservation_request (
    customer_id uuid NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    request_fingerprint char(64) NOT NULL,
    reservation_id uuid NOT NULL UNIQUE,
    PRIMARY KEY (customer_id, idempotency_key),
    FOREIGN KEY (customer_id, reservation_id) REFERENCES reservation (customer_id, id)
        DEFERRABLE INITIALLY DEFERRED
);
