-- tableCode is optional for POST /api/orders. Existing rows keep their table_code; new rows may be NULL.
-- Hibernate ddl-auto=update never relaxes an existing NOT NULL, so this must be a migration. Applied by
-- Flyway after V1. Idempotent: DROP NOT NULL on an already-nullable column is a no-op. Not destructive.
ALTER TABLE customer_orders ALTER COLUMN table_code DROP NOT NULL;
