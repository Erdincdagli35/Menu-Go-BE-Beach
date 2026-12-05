-- Staff identity carries one global operational role; locations belong to orders, not staff.
ALTER TABLE staff_users ADD COLUMN IF NOT EXISTS role VARCHAR(20);

UPDATE staff_users u
SET role = (
    SELECT MIN(r.role)
    FROM staff_user_location_roles r
    WHERE r.staff_user_id = u.id
    GROUP BY r.staff_user_id
    HAVING COUNT(DISTINCT r.role) = 1
)
WHERE EXISTS (
    SELECT 1 FROM staff_user_location_roles r
    WHERE r.staff_user_id = u.id
    GROUP BY r.staff_user_id
    HAVING COUNT(DISTINCT r.role) = 1
);

ALTER TABLE staff_users ADD CONSTRAINT ck_staff_users_role
    CHECK (role IS NULL OR role IN ('MANAGER', 'WAITER', 'KITCHEN', 'BAR'));

ALTER TABLE customer_orders ADD COLUMN IF NOT EXISTS waiter_id BIGINT;
ALTER TABLE customer_orders ADD CONSTRAINT fk_customer_orders_waiter
    FOREIGN KEY (waiter_id) REFERENCES staff_users(id);
CREATE INDEX IF NOT EXISTS idx_customer_orders_waiter_status
    ON customer_orders (waiter_id, status, created_at, id);

CREATE TABLE IF NOT EXISTS waiter_assignment_state (
    id INTEGER PRIMARY KEY,
    last_staff_id BIGINT NULL REFERENCES staff_users(id),
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_waiter_assignment_state_singleton CHECK (id = 1)
);
INSERT INTO waiter_assignment_state (id, last_staff_id)
SELECT 1, NULL
WHERE NOT EXISTS (SELECT 1 FROM waiter_assignment_state WHERE id = 1);
