package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record OrderReadyEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        Instant occurredAt
) {
}
