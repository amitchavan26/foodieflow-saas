package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record OrderCancelledEvent(
        UUID orderId,
        UUID restaurantId,
        UUID customerUserId,
        boolean refundRequired,
        long amountInCents,
        String pspPaymentId,
        String reason,
        Instant occurredAt
) {
}
