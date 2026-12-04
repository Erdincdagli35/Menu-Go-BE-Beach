-- Existing products retain a safe legacy default; new/updated products can set their actual sale unit.
ALTER TABLE items
    ADD COLUMN IF NOT EXISTS unit VARCHAR(24) NOT NULL DEFAULT 'ADET';

-- Snapshot the unit on each order line so historical orders do not change with later menu edits.
ALTER TABLE customer_order_items
    ADD COLUMN IF NOT EXISTS unit VARCHAR(24) NOT NULL DEFAULT 'ADET';