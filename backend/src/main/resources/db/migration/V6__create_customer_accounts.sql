CREATE TABLE customer_account (
    id uuid PRIMARY KEY,
    username varchar(32) NOT NULL UNIQUE CHECK (username ~ '^[a-z0-9_]{4,32}$'),
    display_name varchar(50) NOT NULL CHECK (length(btrim(display_name)) > 0),
    password_hash varchar(60) NOT NULL
);

CREATE TABLE customer_session (
    token_sha256 varchar(64) PRIMARY KEY CHECK (token_sha256 ~ '^[0-9a-f]{64}$'),
    customer_id uuid NOT NULL REFERENCES customer_account(id) ON DELETE CASCADE,
    expires_at timestamptz NOT NULL
);

CREATE INDEX customer_session_customer_idx ON customer_session (customer_id);
