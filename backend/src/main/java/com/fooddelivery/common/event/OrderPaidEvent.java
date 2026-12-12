package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record OrderPaidEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        long totalAmountInCents,
        Instant occurredAt
) {
}
