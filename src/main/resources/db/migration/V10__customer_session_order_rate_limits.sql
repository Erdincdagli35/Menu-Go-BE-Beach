-- Shared per-session order quota. A locked row coordinates requests across application instances.
CREATE TABLE IF NOT EXISTS customer_session_order_rate_limits (
    customer_session_id BIGINT PRIMARY KEY REFERENCES customer_sessions (id) ON DELETE CASCADE,
    window_started_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    request_count INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT ck_customer_session_order_rate_count CHECK (request_count >= 0)
);

-- Preserve sessions created before this migration and initialize their quota windows.
INSERT INTO customer_session_order_rate_limits (customer_session_id, window_started_at, request_count)
SELECT s.id, CURRENT_TIMESTAMP, 0
FROM customer_sessions s
WHERE NOT EXISTS (
    SELECT 1 FROM customer_session_order_rate_limits q
    WHERE q.customer_session_id = s.id
);
