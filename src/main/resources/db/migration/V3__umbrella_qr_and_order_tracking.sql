CREATE TABLE IF NOT EXISTS venue_locations (
    id BIGSERIAL PRIMARY KEY,
    display_name VARCHAR(80) NOT NULL,
    location_type VARCHAR(20) NOT NULL DEFAULT 'UMBRELLA',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS location_qr_tokens (
    id BIGSERIAL PRIMARY KEY,
    location_id BIGINT NOT NULL REFERENCES venue_locations(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX IF NOT EXISTS idx_location_qr_token_hash ON location_qr_tokens(token_hash);

ALTER TABLE customer_orders ADD COLUMN IF NOT EXISTS location_id BIGINT REFERENCES venue_locations(id);
CREATE INDEX IF NOT EXISTS idx_customer_orders_location ON customer_orders(location_id);

CREATE TABLE IF NOT EXISTS order_tracking_tokens (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES customer_orders(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX IF NOT EXISTS idx_order_tracking_token_hash ON order_tracking_tokens(token_hash);
