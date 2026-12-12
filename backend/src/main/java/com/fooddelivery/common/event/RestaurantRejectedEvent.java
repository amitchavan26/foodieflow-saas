package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record RestaurantRejectedEvent(
        UUID restaurantId,
        UUID ownerUserId,
        String restaurantName,
        String reason,
        Instant occurredAt
) {
}
