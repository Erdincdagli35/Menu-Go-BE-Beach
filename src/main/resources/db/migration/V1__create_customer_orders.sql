-- Order tables for the BeachMenu order backend (PostgreSQL), applied by Flyway at startup.
-- Fresh database: creates the tables. Database already created by Hibernate ddl-auto=update: every
-- statement is IF NOT EXISTS, so existing tables and rows are left untouched (never dropped/recreated).
-- Do not edit after release (Flyway checksums it); add a new V<n> migration instead.
CREATE TABLE IF NOT EXISTS customer_orders (
    id            BIGSERIAL PRIMARY KEY,
    table_code    VARCHAR(32),
    status        VARCHAR(16)    NOT NULL,
    note          VARCHAR(500),
    total_amount  NUMERIC(12, 2) NOT NULL,
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_customer_orders_status
        CHECK (status IN ('NEW', 'PREPARING', 'READY', 'DELIVERED', 'CANCELLED'))
);

CREATE TABLE IF NOT EXISTS customer_order_items (
    id            BIGSERIAL PRIMARY KEY,
    order_id      BIGINT         NOT NULL REFERENCES customer_orders (id) ON DELETE CASCADE,
    product_id    BIGINT         NOT NULL,
    product_name  VARCHAR(255)   NOT NULL,
    unit_price    NUMERIC(12, 2) NOT NULL,
    quantity      INTEGER        NOT NULL CHECK (quantity BETWEEN 1 AND 20),
    line_total    NUMERIC(12, 2) NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_customer_orders_status     ON customer_orders (status);
CREATE INDEX IF NOT EXISTS idx_customer_orders_created_at ON customer_orders (created_at);
CREATE INDEX IF NOT EXISTS idx_customer_order_items_order ON customer_order_items (order_id);
