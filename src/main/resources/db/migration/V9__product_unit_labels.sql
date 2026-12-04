-- Optional display unit for menu products and an immutable snapshot on each order line.
-- The menu `items` table is created by Hibernate on a fresh database; its unit_label column
-- is therefore managed by the mapped entity (ddl-auto=update). Keep the order-line snapshot
-- here because customer_order_items is created by the earlier Flyway migration.
ALTER TABLE customer_order_items ADD COLUMN IF NOT EXISTS unit_label VARCHAR(32);
