-- Optional display unit for menu products and an immutable snapshot on each order line.
ALTER TABLE items ADD COLUMN IF NOT EXISTS unit_label VARCHAR(32);
ALTER TABLE customer_order_items ADD COLUMN IF NOT EXISTS unit_label VARCHAR(32);
