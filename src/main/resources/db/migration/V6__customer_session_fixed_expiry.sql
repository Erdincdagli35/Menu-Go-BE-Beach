-- Enforce the approved fixed 24-hour customer-session lifetime.
-- Existing sessions receive an expiry based on their original creation time; activity never extends it.
ALTER TABLE customer_sessions ADD COLUMN IF NOT EXISTS expires_at TIMESTAMP(6) WITH TIME ZONE;
UPDATE customer_sessions
SET expires_at = created_at + INTERVAL '24 hours'
WHERE expires_at IS NULL;
ALTER TABLE customer_sessions ALTER COLUMN expires_at SET NOT NULL;
CREATE INDEX IF NOT EXISTS idx_customer_sessions_expires_at ON customer_sessions (expires_at);
