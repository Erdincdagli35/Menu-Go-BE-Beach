-- Optional HTTPS image URL for each menu item. Existing rows remain valid.
-- Some clean test schemas create the JPA-owned items table after Flyway; IF EXISTS keeps that path safe.
ALTER TABLE IF EXISTS items ADD COLUMN IF NOT EXISTS image_url VARCHAR(2048);
