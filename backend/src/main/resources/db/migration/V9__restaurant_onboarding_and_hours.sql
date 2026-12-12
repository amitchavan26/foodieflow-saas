-- V9__restaurant_onboarding_and_hours.sql
-- Adds restaurant cuisine, normalized opening hours, one-active-restaurant-per-owner uniqueness,
-- and catalog lookup indexes.

ALTER TABLE restaurants
    ADD COLUMN IF NOT EXISTS cuisine VARCHAR(100);

CREATE UNIQUE INDEX IF NOT EXISTS uq_restaurants_owner_active
    ON restaurants(owner_user_id)
    WHERE deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS restaurant_opening_hours (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    restaurant_id UUID NOT NULL REFERENCES restaurants(id) ON DELETE CASCADE,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    open_time VARCHAR(5),
    close_time VARCHAR(5),
    is_closed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (restaurant_id, day_of_week)
);

CREATE INDEX IF NOT EXISTS idx_opening_hours_restaurant ON restaurant_opening_hours(restaurant_id);
CREATE INDEX IF NOT EXISTS idx_menu_categories_restaurant ON menu_categories(restaurant_id);
CREATE INDEX IF NOT EXISTS idx_menu_items_category ON menu_items(category_id);
