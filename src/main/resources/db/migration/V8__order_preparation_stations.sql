ALTER TABLE items
    ADD COLUMN IF NOT EXISTS preparation_station VARCHAR(16);

UPDATE items
SET preparation_station = CASE
    WHEN beach_category IN ('HotDrinks', 'ColdDrinks', 'Beer') THEN 'BAR'
    ELSE 'KITCHEN'
END
WHERE preparation_station IS NULL;

ALTER TABLE items
    ALTER COLUMN preparation_station SET DEFAULT 'KITCHEN',
    ALTER COLUMN preparation_station SET NOT NULL;

ALTER TABLE customer_order_items
    ADD COLUMN IF NOT EXISTS preparation_station VARCHAR(16);

UPDATE customer_order_items coi
SET preparation_station = CASE
    WHEN i.preparation_station IN ('BAR', 'KITCHEN') THEN i.preparation_station
    ELSE 'KITCHEN'
END
FROM items i
WHERE coi.product_id = i.id
  AND coi.preparation_station IS NULL;

UPDATE customer_order_items
SET preparation_station = 'KITCHEN'
WHERE preparation_station IS NULL;

ALTER TABLE customer_order_items
    ALTER COLUMN preparation_station SET DEFAULT 'KITCHEN',
    ALTER COLUMN preparation_station SET NOT NULL;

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