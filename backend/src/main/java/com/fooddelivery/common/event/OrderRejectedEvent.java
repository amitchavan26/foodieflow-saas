package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record OrderRejectedEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        long amountInCents,
        String pspPaymentId,
        String reason,
        Instant occurredAt
) {
}
