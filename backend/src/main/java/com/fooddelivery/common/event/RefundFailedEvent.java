package com.fooddelivery.common.event;

import java.time.Instant;
import java.util.UUID;

public record RefundFailedEvent(
        UUID orderId,
        UUID customerUserId,
        long amountInCents,
        String failureReason,
        Instant occurredAt
) {
}
