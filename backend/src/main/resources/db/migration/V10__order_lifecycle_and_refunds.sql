-- V10__order_lifecycle_and_refunds.sql
-- Adds PSP payment id, rejection reason, lifecycle timestamps to orders,
-- and creates the payment-owned refunds table.

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS psp_payment_id VARCHAR(64),
    ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(300),
    ADD COLUMN IF NOT EXISTS paid_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS accepted_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS preparing_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS ready_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX IF NOT EXISTS idx_orders_restaurant_status_created
    ON orders(restaurant_id, status, created_at DESC);

CREATE TABLE IF NOT EXISTS refunds (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id) ON DELETE CASCADE,
    amount_in_cents BIGINT NOT NULL CHECK (amount_in_cents > 0),
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    psp_refund_id VARCHAR(64),
    reason VARCHAR(300),
    failure_reason VARCHAR(500),
    attempts INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_refunds_status_updated ON refunds(status, updated_at);
