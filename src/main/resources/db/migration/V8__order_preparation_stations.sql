-- Product rows are managed by Hibernate (the legacy items table is not Flyway-owned).
-- The product entity adds preparation_station with ddl-auto=update; the lifecycle callback supplies its default.
ALTER TABLE customer_order_items
    ADD COLUMN IF NOT EXISTS preparation_station VARCHAR(16) DEFAULT 'KITCHEN' NOT NULL;

CREATE TABLE IF NOT EXISTS order_preparation_tasks (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES customer_orders(id) ON DELETE CASCADE,
    station VARCHAR(16) NOT NULL CHECK (station IN ('BAR', 'KITCHEN')),
    status VARCHAR(16) NOT NULL DEFAULT 'NEW'
        CHECK (status IN ('NEW', 'PREPARING', 'READY', 'CANCELLED')),
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_order_preparation_station UNIQUE (order_id, station)
);

CREATE INDEX IF NOT EXISTS idx_preparation_station_status_created
    ON order_preparation_tasks (station, status, created_at);
