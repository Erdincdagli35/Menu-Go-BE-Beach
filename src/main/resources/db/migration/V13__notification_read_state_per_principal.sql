-- Notification read state belongs to the authenticated principal, not the whole venue.
-- This prevents one staff member marking an event as read for every other staff member.
CREATE TABLE IF NOT EXISTS order_notification_reads (
    notification_id BIGINT NOT NULL REFERENCES order_notifications(id) ON DELETE CASCADE,
    principal_key VARCHAR(180) NOT NULL,
    read_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (notification_id, principal_key)
);

CREATE INDEX IF NOT EXISTS idx_order_notification_reads_principal
    ON order_notification_reads (principal_key, read_at);
