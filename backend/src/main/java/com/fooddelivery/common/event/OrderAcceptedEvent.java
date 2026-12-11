package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record OrderAcceptedEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        Instant occurredAt
) {
}
