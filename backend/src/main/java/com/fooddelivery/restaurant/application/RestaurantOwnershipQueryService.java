package com.fooddelivery.restaurant.application;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RestaurantOwnershipQueryService implements RestaurantOwnershipQuery {

    private final RestaurantAccessService restaurantAccessService;

    @Override
    @Transactional(readOnly = true)
    public void requireOwnedRestaurant(UUID restaurantId) {
        restaurantAccessService.requireOwnedRestaurant(restaurantId);
    }
}
