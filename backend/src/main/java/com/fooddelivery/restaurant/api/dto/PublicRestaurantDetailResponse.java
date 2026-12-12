package com.fooddelivery.restaurant.api.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.fooddelivery.restaurant.domain.Restaurant;

public record PublicRestaurantDetailResponse(
        UUID id,
        String name,
        String slug,
        String description,
        String cuisine,
        String phone,
        String addressLine,
        BigDecimal latitude,
        BigDecimal longitude,
        String status,
        Integer prepTimeMinutes,
        Integer deliveryRadiusMeters,
        List<OpeningHourDto> openingHours,
        List<MenuCategoryResponse> categories,
        List<MenuItemResponse> menuItems
) {
    public static PublicRestaurantDetailResponse from(
            Restaurant restaurant,
            List<OpeningHourDto> openingHours,
            List<MenuCategoryResponse> categories,
            List<MenuItemResponse> menuItems
    ) {
        return new PublicRestaurantDetailResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getSlug(),
                restaurant.getDescription(),
                restaurant.getCuisine(),
                restaurant.getPhone(),
                restaurant.getAddressLine(),
                restaurant.getLatitude(),
                restaurant.getLongitude(),
                restaurant.getStatus().name(),
                restaurant.getPrepTimeMinutes(),
                restaurant.getDeliveryRadiusMeters(),
                openingHours,
                categories,
                menuItems
        );
    }
}
