package com.fooddelivery.restaurant.application;

import java.util.Optional;
import java.util.UUID;

public interface RestaurantOwnerQuery {

    Optional<RestaurantOwnerInfo> findRestaurantOwner(UUID restaurantId);

    record RestaurantOwnerInfo(UUID restaurantId, UUID ownerUserId, String restaurantName) {
    }
}
