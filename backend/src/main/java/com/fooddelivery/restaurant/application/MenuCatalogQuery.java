package com.fooddelivery.restaurant.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fooddelivery.restaurant.domain.RestaurantStatus;

public interface MenuCatalogQuery {

    Optional<OrderableRestaurant> findOrderableRestaurant(UUID restaurantId);

    List<CatalogItem> findItems(UUID restaurantId, Collection<UUID> menuItemIds);

    record OrderableRestaurant(UUID id, UUID ownerUserId, RestaurantStatus status, boolean paused) {
        public boolean canAcceptOrders() {
            return status == RestaurantStatus.ACTIVE && !paused;
        }
    }

    record CatalogItem(
            UUID id,
            UUID restaurantId,
            String name,
            long priceInCents,
            boolean available,
            Instant deletedAt
    ) {
        public boolean isOrderable() {
            return available && deletedAt == null;
        }
    }
}

