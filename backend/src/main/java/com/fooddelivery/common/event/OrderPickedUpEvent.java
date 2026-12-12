package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record OrderPickedUpEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        UUID driverUserId,
        Instant occurredAt
) {
}
