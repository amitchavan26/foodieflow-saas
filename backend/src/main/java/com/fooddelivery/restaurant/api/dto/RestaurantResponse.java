package com.fooddelivery.restaurant.api.dto;

import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository.RestaurantSearchRow;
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
    Integer deliveryRadiusMeters,
    Double distanceMeters
) {
    public RestaurantResponse(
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
        this(id, name, addressLine, status, prepTimeMinutes, cuisine, description,
                latitude, longitude, deliveryRadiusMeters, null);
    }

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
            restaurant.getDeliveryRadiusMeters(),
            null
        );
    }

    public static RestaurantResponse fromSearchRow(RestaurantSearchRow row) {
        return new RestaurantResponse(
            row.getId(),
            row.getName(),
            row.getAddressLine(),
            row.getStatus(),
            row.getPrepTimeMinutes(),
            row.getCuisine(),
            row.getDescription(),
            row.getLatitude(),
            row.getLongitude(),
            row.getDeliveryRadiusMeters(),
            row.getDistanceMeters()
        );
    }
}