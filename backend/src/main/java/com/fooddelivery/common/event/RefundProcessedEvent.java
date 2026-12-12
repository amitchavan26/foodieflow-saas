package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record RefundProcessedEvent(
        UUID orderId,
        UUID customerUserId,
        long amountInCents,
        Instant occurredAt
) {
}
