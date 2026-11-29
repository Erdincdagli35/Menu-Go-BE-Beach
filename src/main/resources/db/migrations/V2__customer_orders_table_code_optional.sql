-- tableCode is optional for POST /api/orders. Existing rows keep their table_code; new rows may be NULL.
-- ddl-auto=update does NOT relax an existing NOT NULL constraint, so run this once on databases
-- created before this change (idempotent: DROP NOT NULL on an already-nullable column is a no-op).
ALTER TABLE customer_orders ALTER COLUMN table_code DROP NOT NULL;
