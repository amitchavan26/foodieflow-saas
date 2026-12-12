package com.fooddelivery.restaurant.application;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface RestaurantDispatchQuery {

    Optional<RestaurantDispatchInfo> findRestaurantForDispatch(UUID restaurantId);

    Map<UUID, RestaurantDispatchInfo> findRestaurantsByIds(Collection<UUID> restaurantIds);

    record RestaurantDispatchInfo(
            UUID id,
            String name,
            String addressLine,
            double latitude,
            double longitude,
            boolean hasLocation
    ) {
    }
}
