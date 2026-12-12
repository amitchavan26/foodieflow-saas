-- V12__admin_console_and_audit.sql
-- Adds rejection/suspension reasons, updates active restaurant uniqueness to allow
-- re-application after rejection, adds admin listing/search indexes, and creates admin_audit_logs.

ALTER TABLE restaurants
    ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(300),
    ADD COLUMN IF NOT EXISTS suspension_reason VARCHAR(300);

DROP INDEX IF EXISTS uq_restaurants_owner_active;
CREATE UNIQUE INDEX IF NOT EXISTS uq_restaurants_owner_active
    ON restaurants(owner_user_id)
    WHERE deleted_at IS NULL AND status <> 'REJECTED';

CREATE INDEX IF NOT EXISTS idx_restaurants_status_created
    ON restaurants(status, created_at DESC);

ALTER TABLE delivery_partners
    ADD COLUMN IF NOT EXISTS suspension_reason VARCHAR(300);

CREATE INDEX IF NOT EXISTS idx_delivery_partners_status_created
    ON delivery_partners(status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_users_lower_email
    ON users(LOWER(email));

CREATE INDEX IF NOT EXISTS idx_users_role_status_created
    ON users(role, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_orders_status_created
    ON orders(status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_orders_created_at
    ON orders(created_at DESC);

CREATE TABLE IF NOT EXISTS admin_audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_user_id UUID NOT NULL REFERENCES users(id),
    action VARCHAR(80) NOT NULL,
    target_type VARCHAR(40) NOT NULL,
    target_id UUID NOT NULL,
    reason VARCHAR(300),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_action_created
    ON admin_audit_logs(action, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_audit_logs_target_created
    ON admin_audit_logs(target_type, created_at DESC);
