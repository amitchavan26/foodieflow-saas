package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record OrderDeliveredEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        UUID driverUserId,
        Instant occurredAt
) {
}
