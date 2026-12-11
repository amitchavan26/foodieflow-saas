-- Align delivery_partners with single-identity users(id) model:
-- drivers authenticate as users(role = DRIVER) linked via delivery_partners.user_id.
-- Drop duplicate credential columns added in V6/V7 (unused in application code).
ALTER TABLE delivery_partners
    DROP COLUMN IF EXISTS email,
    DROP COLUMN IF EXISTS phone,
    DROP COLUMN IF EXISTS password_hash,
    DROP COLUMN IF EXISTS full_name;

CREATE INDEX IF NOT EXISTS idx_delivery_partners_status ON delivery_partners(status);
