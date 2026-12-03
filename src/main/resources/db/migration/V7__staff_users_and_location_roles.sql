-- User Profiles foundation: staff identities and per-location role assignments.
-- Passwords are stored only as adaptive hashes. Role is scoped to a venue location so a staff member
-- cannot gain access to another location by changing a client-supplied identifier.
CREATE TABLE IF NOT EXISTS staff_users (
    id BIGSERIAL PRIMARY KEY,
    username VARCHAR(80) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_staff_users_username UNIQUE (username),
    CONSTRAINT ck_staff_users_username_not_blank CHECK (LENGTH(TRIM(username)) > 0),
    CONSTRAINT ck_staff_users_display_name_not_blank CHECK (LENGTH(TRIM(display_name)) > 0)
);

CREATE TABLE IF NOT EXISTS staff_user_location_roles (
    id BIGSERIAL PRIMARY KEY,
    staff_user_id BIGINT NOT NULL REFERENCES staff_users(id) ON DELETE CASCADE,
    location_id BIGINT NOT NULL REFERENCES venue_locations(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_staff_user_location_role UNIQUE (staff_user_id, location_id),
    CONSTRAINT ck_staff_user_location_role CHECK (role IN ('MANAGER', 'WAITER', 'KITCHEN', 'BAR'))
);

CREATE INDEX IF NOT EXISTS idx_staff_user_location_roles_location
    ON staff_user_location_roles (location_id, role);
CREATE INDEX IF NOT EXISTS idx_staff_users_active_username
    ON staff_users (username) WHERE active = TRUE;
