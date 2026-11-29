-- Align order_items with catalog snapshots and persist the PSP order id.

ALTER TABLE order_items
    ADD COLUMN IF NOT EXISTS restaurant_id UUID REFERENCES restaurants(id),
    ADD COLUMN IF NOT EXISTS name_snapshot VARCHAR(200),
    ADD COLUMN IF NOT EXISTS notes VARCHAR(300),
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

UPDATE order_items oi
SET restaurant_id = o.restaurant_id,
    name_snapshot = COALESCE(oi.name_snapshot, 'Menu item')
FROM orders o
WHERE o.id = oi.order_id
  AND (oi.restaurant_id IS NULL OR oi.name_snapshot IS NULL);

ALTER TABLE order_items
    ALTER COLUMN restaurant_id SET NOT NULL,
    ALTER COLUMN name_snapshot SET NOT NULL;

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS psp_order_id VARCHAR(64);

CREATE INDEX IF NOT EXISTS idx_orders_psp_order_id ON orders(psp_order_id);
