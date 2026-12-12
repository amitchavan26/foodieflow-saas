package com.fooddelivery.restaurant.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.fooddelivery.restaurant.domain.Restaurant;

public record AdminRestaurantResponse(
        UUID id,
        UUID ownerUserId,
        String name,
        String slug,
        String cuisine,
        String addressLine,
        String status,
        boolean paused,
        String rejectionReason,
        String suspensionReason,
        Instant createdAt,
        Instant updatedAt
) {
    public static AdminRestaurantResponse fromEntity(Restaurant r) {
        return new AdminRestaurantResponse(
                r.getId(),
                r.getOwnerUserId(),
                r.getName(),
                r.getSlug(),
                r.getCuisine(),
                r.getAddressLine(),
                r.getStatus().name(),
                r.isPaused(),
                r.getRejectionReason(),
                r.getSuspensionReason(),
                r.getCreatedAt(),
                r.getUpdatedAt()
        );
    }
}
