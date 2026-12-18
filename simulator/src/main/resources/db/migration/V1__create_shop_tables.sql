CREATE TABLE products (
    sku          VARCHAR(50)  PRIMARY KEY,
    name         VARCHAR(255) NOT NULL,
    price_cents  BIGINT       NOT NULL,
    stock        INTEGER      NOT NULL CHECK (stock >= 0)
);

CREATE TABLE orders (
    id           UUID PRIMARY KEY,
    sku          VARCHAR(50)  NOT NULL REFERENCES products (sku),
    quantity     INTEGER      NOT NULL CHECK (quantity > 0),
    total_cents  BIGINT       NOT NULL,
    status       VARCHAR(50)  NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL
);

CREATE TABLE payments (
    id            UUID PRIMARY KEY,
    order_id      UUID         NOT NULL UNIQUE REFERENCES orders (id),
    amount_cents  BIGINT       NOT NULL,
    status        VARCHAR(50)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL
);

INSERT INTO products (sku, name, price_cents, stock) VALUES
    ('KEYBOARD-01', 'Mechanical keyboard', 8999, 100000),
    ('MOUSE-01', 'Wireless mouse', 3999, 100000),
    ('MONITOR-01', '27-inch monitor', 24999, 100000);