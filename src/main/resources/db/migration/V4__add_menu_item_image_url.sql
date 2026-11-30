-- Optional HTTPS image URL for each menu item. Existing rows remain valid.
ALTER TABLE items ADD COLUMN IF NOT EXISTS image_url VARCHAR(2048);
