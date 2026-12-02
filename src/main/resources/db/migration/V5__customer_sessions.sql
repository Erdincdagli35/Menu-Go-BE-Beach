-- Order Flow slice 1: customer sessions bound to a verified umbrella QR.
-- A session is created from a valid QR token; orders derive their location from the session, never from the client.
-- Additive and idempotent (IF NOT EXISTS); no existing rows are modified. Rollback (manual, only if no session-bound
-- orders must be kept): ALTER TABLE customer_orders DROP COLUMN customer_session_id; DROP TABLE customer_sessions;
CREATE TABLE IF NOT EXISTS customer_sessions (
    id             BIGSERIAL PRIMARY KEY,
    location_id    BIGINT       NOT NULL REFERENCES venue_locations (id),
    qr_token_id    BIGINT       NOT NULL REFERENCES location_qr_tokens (id),
    token_hash     VARCHAR(64)  NOT NULL UNIQUE,
    created_at     TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    last_seen_at   TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    revoked_at     TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX IF NOT EXISTS idx_customer_sessions_location ON customer_sessions (location_id);

ALTER TABLE customer_orders ADD COLUMN IF NOT EXISTS customer_session_id BIGINT REFERENCES customer_sessions (id);
CREATE INDEX IF NOT EXISTS idx_customer_orders_session ON customer_orders (customer_session_id);
