package com.fooddelivery.restaurant.api.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.fooddelivery.restaurant.domain.Restaurant;

public record OwnerRestaurantResponse(
        UUID id,
        UUID ownerUserId,
        String name,
        String slug,
        String description,
        String cuisine,
        String phone,
        String addressLine,
        BigDecimal latitude,
        BigDecimal longitude,
        String status,
        boolean paused,
        Integer prepTimeMinutes,
        Integer deliveryRadiusMeters,
        List<OpeningHourDto> openingHours,
        String rejectionReason,
        String suspensionReason
) {
    public static OwnerRestaurantResponse fromEntity(Restaurant restaurant, List<OpeningHourDto> openingHours) {
        return new OwnerRestaurantResponse(
                restaurant.getId(),
                restaurant.getOwnerUserId(),
                restaurant.getName(),
                restaurant.getSlug(),
                restaurant.getDescription(),
                restaurant.getCuisine(),
                restaurant.getPhone(),
                restaurant.getAddressLine(),
                restaurant.getLatitude(),
                restaurant.getLongitude(),
                restaurant.getStatus().name(),
                restaurant.isPaused(),
                restaurant.getPrepTimeMinutes(),
                restaurant.getDeliveryRadiusMeters(),
                openingHours,
                restaurant.getRejectionReason(),
                restaurant.getSuspensionReason()
        );
    }
}
