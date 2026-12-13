CREATE TABLE category (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug varchar(80) NOT NULL UNIQUE,
    name varchar(100) NOT NULL
);

CREATE TABLE product (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category_id bigint NOT NULL REFERENCES category (id),
    slug varchar(120) NOT NULL UNIQUE,
    type varchar(16) NOT NULL CHECK (type IN ('SHIPPING', 'RESERVATION')),
    name varchar(150) NOT NULL,
    description text NOT NULL,
    base_price bigint NOT NULL CHECK (base_price >= 0),
    attributes jsonb NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(attributes) = 'object'),
    reservation_duration_minutes integer,
    UNIQUE (id, type),
    CHECK (
        (type = 'SHIPPING' AND reservation_duration_minutes IS NULL)
        OR (type = 'RESERVATION' AND reservation_duration_minutes IS NOT NULL AND reservation_duration_minutes > 0)
    )
);

CREATE TABLE product_option (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id bigint NOT NULL REFERENCES product (id),
    name varchar(100) NOT NULL,
    price_delta bigint NOT NULL CHECK (price_delta >= 0),
    UNIQUE (product_id, name)
);

CREATE TABLE shipping_stock (
    product_id bigint PRIMARY KEY,
    product_type varchar(16) NOT NULL DEFAULT 'SHIPPING' CHECK (product_type = 'SHIPPING'),
    remaining_quantity integer NOT NULL CHECK (remaining_quantity >= 0),
    FOREIGN KEY (product_id, product_type) REFERENCES product (id, type)
);

CREATE INDEX product_base_price_id_idx ON product (base_price, id);
CREATE INDEX product_category_base_price_id_idx ON product (category_id, base_price, id);
