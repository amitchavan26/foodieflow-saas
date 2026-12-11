package com.fooddelivery.restaurant.application;

import java.util.UUID;

public interface RestaurantOwnershipQuery {

    /**
     * Verifies that the specified restaurant exists (non-deleted) and is owned by the
     * currently authenticated user, throwing 404 otherwise.
     */
    void requireOwnedRestaurant(UUID restaurantId);
}
