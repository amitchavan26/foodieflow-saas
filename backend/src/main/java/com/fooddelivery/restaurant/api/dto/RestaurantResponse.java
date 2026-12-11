package com.fooddelivery.restaurant.api.dto;

import com.fooddelivery.restaurant.domain.Restaurant;
import java.math.BigDecimal;
import java.util.UUID;

public record RestaurantResponse(
    UUID id,
    String name,
    String addressLine,
    String status,
    Integer prepTimeMinutes,
    String cuisine,
    String description,
    BigDecimal latitude,
    BigDecimal longitude,
    Integer deliveryRadiusMeters
) {
    public static RestaurantResponse fromEntity(Restaurant restaurant) {
        return new RestaurantResponse(
            restaurant.getId(),
            restaurant.getName(),
            restaurant.getAddressLine(),
            restaurant.getStatus().name(),
            restaurant.getPrepTimeMinutes(),
            restaurant.getCuisine(),
            restaurant.getDescription(),
            restaurant.getLatitude(),
            restaurant.getLongitude(),
            restaurant.getDeliveryRadiusMeters()
        );
    }
}