-- Align Flyway schema with JPA entities (safe on databases Hibernate already altered)
ALTER TABLE delivery_partners
    ADD COLUMN IF NOT EXISTS full_name VARCHAR(200) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS password_hash VARCHAR(255) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS phone VARCHAR(20) NOT NULL DEFAULT '';
ALTER TABLE delivery_partners
    ALTER COLUMN full_name DROP DEFAULT,
    ALTER COLUMN password_hash DROP DEFAULT,
    ALTER COLUMN phone DROP DEFAULT;
ALTER TABLE menu_categories
    ADD COLUMN IF NOT EXISTS sort_order INT NOT NULL DEFAULT 0;