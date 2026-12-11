-- V11__delivery_and_driver_location.sql
-- Adds driver live-location/availability columns to delivery_partners
-- and creates the deliveries table for dispatch and delivery lifecycle tracking.

ALTER TABLE delivery_partners
    ADD COLUMN IF NOT EXISTS current_location GEOGRAPHY(POINT, 4326),
    ADD COLUMN IF NOT EXISTS last_location_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS available_since TIMESTAMP WITH TIME ZONE;

CREATE INDEX IF NOT EXISTS idx_delivery_partners_location_gist
    ON delivery_partners USING GIST(current_location);

CREATE INDEX IF NOT EXISTS idx_delivery_partners_online_available
    ON delivery_partners(status, available_since ASC, id ASC)
    WHERE status = 'ONLINE';

CREATE INDEX IF NOT EXISTS idx_orders_ready_dispatch
    ON orders(ready_at ASC, created_at ASC)
    WHERE status = 'READY' AND delivery_partner_id IS NULL;

CREATE TABLE IF NOT EXISTS deliveries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id) ON DELETE CASCADE,
    restaurant_id UUID NOT NULL REFERENCES restaurants(id),
    driver_user_id UUID NOT NULL REFERENCES users(id),
    status VARCHAR(32) NOT NULL DEFAULT 'ASSIGNED',
    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    picked_up_at TIMESTAMP WITH TIME ZONE,
    delivered_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_deliveries_driver_status
    ON deliveries(driver_user_id, status, assigned_at DESC);

CREATE INDEX IF NOT EXISTS idx_deliveries_restaurant
    ON deliveries(restaurant_id);
