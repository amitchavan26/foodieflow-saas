package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record RestaurantApprovedEvent(
        UUID restaurantId,
        UUID ownerUserId,
        String restaurantName,
        Instant occurredAt
) {
}
